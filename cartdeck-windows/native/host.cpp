// Experimental isolated libretro host. No external ROM or BIOS bundled.
#include <windows.h>
#include <mmsystem.h>
#include <GameInput.h>
#include <array>
#include <memory>
#include <fcntl.h>
#include <io.h>
#include <libretro.h>
#include <cstdio>
#include <cstdint>
#include <vector>
#include <string>
#include <filesystem>
#include <fstream>
#include <chrono>
#include <thread>
#include <stdexcept>
#include <algorithm>
namespace fs=std::filesystem;
static unsigned pixel=RETRO_PIXEL_FORMAT_0RGB1555;
static std::vector<uint32_t> frame(240*160);
static bool fresh=false;
static bool environment(unsigned cmd,void* data){
  switch(cmd){
    case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
      pixel=*static_cast<unsigned*>(data);
      return pixel==RETRO_PIXEL_FORMAT_RGB565||pixel==RETRO_PIXEL_FORMAT_XRGB8888||pixel==RETRO_PIXEL_FORMAT_0RGB1555;
    case RETRO_ENVIRONMENT_GET_CAN_DUPE: *static_cast<bool*>(data)=true;return true;
    case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: *static_cast<bool*>(data)=false;return true;
    case RETRO_ENVIRONMENT_GET_VARIABLE: static_cast<retro_variable*>(data)->value=nullptr;return false;
    case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
    case RETRO_ENVIRONMENT_SET_VARIABLES:
    case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME: return true;
    default:return false;
  }
}
static void video(const void* data,unsigned w,unsigned h,size_t pitch){
  if(!data||w!=240||h!=160)return;
  for(unsigned y=0;y<h;y++)for(unsigned x=0;x<w;x++){
    const auto* row=static_cast<const uint8_t*>(data)+y*pitch;
    uint32_t r,g,b;
    if(pixel==RETRO_PIXEL_FORMAT_XRGB8888){auto p=reinterpret_cast<const uint32_t*>(row)[x];r=(p>>16)&255;g=(p>>8)&255;b=p&255;}
    else{auto p=reinterpret_cast<const uint16_t*>(row)[x];r=((p>>(pixel==RETRO_PIXEL_FORMAT_RGB565?11:10))&31)*255/31;g=((p>>5)&(pixel==RETRO_PIXEL_FORMAT_RGB565?63:31))*255/(pixel==RETRO_PIXEL_FORMAT_RGB565?63:31);b=(p&31)*255/31;}
    frame[y*w+x]=0xff000000u|(r<<16)|(g<<8)|b;
  }
  fresh=true;
}
// Native PCM output with bounded buffers; never queue unbounded audio.
class Audio {
  struct Block { WAVEHDR header{}; std::array<int16_t,4096> samples{}; };
  HWAVEOUT device=nullptr; std::array<Block,4> blocks{}; size_t cursor=0;
public:
  void silence(){if(device)waveOutReset(device);}
  bool open(unsigned rate){
    WAVEFORMATEX format{};format.wFormatTag=WAVE_FORMAT_PCM;format.nChannels=2;
    format.nSamplesPerSec=rate;format.wBitsPerSample=16;format.nBlockAlign=4;format.nAvgBytesPerSec=rate*4;
    if(waveOutOpen(&device,WAVE_MAPPER,&format,0,0,CALLBACK_NULL)!=MMSYSERR_NOERROR){device=nullptr;return false;}
    return true;
  }
  void write(const int16_t* data,size_t frames){
    if(!device)return;
    while(frames){
      auto& b=blocks[cursor];if(b.header.dwFlags&WHDR_PREPARED){
        if(!(b.header.dwFlags&WHDR_DONE))return;
        if(waveOutUnprepareHeader(device,&b.header,sizeof(WAVEHDR))!=MMSYSERR_NOERROR)return;
      }
      size_t n=std::min<size_t>(frames,b.samples.size()/2);
      std::copy_n(data,n*2,b.samples.begin());b.header={};b.header.lpData=reinterpret_cast<char*>(b.samples.data());b.header.dwBufferLength=static_cast<DWORD>(n*4);
      if(waveOutPrepareHeader(device,&b.header,sizeof(WAVEHDR))!=MMSYSERR_NOERROR)return;
      if(waveOutWrite(device,&b.header,sizeof(WAVEHDR))!=MMSYSERR_NOERROR)return;
      cursor=(cursor+1)%blocks.size();data+=n*2;frames-=n;
    }
  }
  ~Audio(){if(device){waveOutReset(device);for(auto& b:blocks)if(b.header.dwFlags&WHDR_PREPARED)waveOutUnprepareHeader(device,&b.header,sizeof(WAVEHDR));waveOutClose(device);}}
};
static Audio output;
static uint64_t audioFrames=0;
static void audio(int16_t l,int16_t r){int16_t pair[2]={l,r};output.write(pair,1);++audioFrames;}
static size_t audioBatch(const int16_t* p,size_t n){output.write(p,n);audioFrames+=n;return n;}
using namespace GameInput::v4;
static IGameInput* gameInput=nullptr;
static uint16_t keyboard=0, pad=0;
static bool focused=false, quitting=false, connected=false, paused=false, checkpointRequested=false, restartRequested=false, resetClock=false;
static uint16_t bit(unsigned id){return static_cast<uint16_t>(1u<<id);}
static void poll(){
  pad=0; bool available=false;
  if(gameInput&&focused&&!paused){
    IGameInputReading* reading=nullptr;
    if(SUCCEEDED(gameInput->GetCurrentReading(GameInputKindGamepad,nullptr,&reading))&&reading){
      GameInputGamepadState s{};
      if(reading->GetGamepadState(&s)){
        available=true;
        auto map=[&](GameInputGamepadButtons b,unsigned id){if(s.buttons&b)pad|=bit(id);};
        map(GameInputGamepadA,RETRO_DEVICE_ID_JOYPAD_B);map(GameInputGamepadB,RETRO_DEVICE_ID_JOYPAD_A);
        map(GameInputGamepadLeftShoulder,RETRO_DEVICE_ID_JOYPAD_L);map(GameInputGamepadRightShoulder,RETRO_DEVICE_ID_JOYPAD_R);
        map(GameInputGamepadMenu,RETRO_DEVICE_ID_JOYPAD_START);map(GameInputGamepadView,RETRO_DEVICE_ID_JOYPAD_SELECT);
        map(GameInputGamepadDPadUp,RETRO_DEVICE_ID_JOYPAD_UP);map(GameInputGamepadDPadDown,RETRO_DEVICE_ID_JOYPAD_DOWN);
        map(GameInputGamepadDPadLeft,RETRO_DEVICE_ID_JOYPAD_LEFT);map(GameInputGamepadDPadRight,RETRO_DEVICE_ID_JOYPAD_RIGHT);
        if(s.leftThumbstickX>0.5f)pad|=bit(RETRO_DEVICE_ID_JOYPAD_RIGHT);
        if(s.leftThumbstickX<-0.5f)pad|=bit(RETRO_DEVICE_ID_JOYPAD_LEFT);
        if(s.leftThumbstickY>0.5f)pad|=bit(RETRO_DEVICE_ID_JOYPAD_UP);
        if(s.leftThumbstickY<-0.5f)pad|=bit(RETRO_DEVICE_ID_JOYPAD_DOWN);
      }
      reading->Release();
    }
  }
  if(available!=connected){connected=available;fprintf(stderr,"GAMEPAD_%s\n",connected?"CONNECTED":"NEUTRAL");}
}
static int16_t input(unsigned port,unsigned device,unsigned index,unsigned id){
  if(port||device!=RETRO_DEVICE_JOYPAD||index)return 0;
  uint16_t mask=focused&&!paused?keyboard|pad:0;
  if(id==RETRO_DEVICE_ID_JOYPAD_MASK)return static_cast<int16_t>(mask);
  return id<16&&(mask&bit(id))?1:0;
}
static void applyCommand(const unsigned char* p){
  if(p[0]=='Q'){quitting=true;keyboard=pad=0;focused=false;}
  else if(p[0]=='P'){paused=true;keyboard=pad=0;output.silence();fprintf(stderr,"SESSION_PAUSED\n");}
  else if(p[0]=='R'){paused=false;keyboard=pad=0;resetClock=true;fprintf(stderr,"SESSION_RESUMED\n");}
  else if(p[0]=='S'){checkpointRequested=true;}
  else if(p[0]=='T'){restartRequested=true;}
  else if(p[0]=='I'){focused=p[1]!=0;keyboard=focused&&!paused?static_cast<uint16_t>(p[2]|(p[3]<<8)):0;if(!focused)pad=0;}
}
static void commands(){
  auto h=GetStdHandle(STD_INPUT_HANDLE);DWORD n=0;
  while(PeekNamedPipe(h,nullptr,0,nullptr,&n,nullptr)&&n>=4){
    unsigned char p[4];DWORD got=0;if(!ReadFile(h,p,4,&got,nullptr)||got!=4){quitting=true;return;}
    applyCommand(p);
  }
  if(!PeekNamedPipe(h,nullptr,0,nullptr,&n,nullptr))quitting=true;
}
template<class T> T symbol(HMODULE dll,const char* name){auto p=GetProcAddress(dll,name);if(!p)throw std::runtime_error(name);return reinterpret_cast<T>(p);}
#define FN(n) auto n=symbol<decltype(&::n)>(dll,#n)
int wmain(int argc,wchar_t** argv){
  try{
    if(argc!=4&&argc!=5)throw std::runtime_error("usage: host core.dll game.gba save.sav [--smoke|--resume]");
    bool smoke=argc==5&&std::wstring(argv[4])==L"--smoke";
    bool resume=argc==5&&std::wstring(argv[4])==L"--resume";
    if(argc==5&&!smoke&&!resume)throw std::runtime_error("unknown option");
    auto dll=LoadLibraryW(argv[1]);if(!dll)throw std::runtime_error("core DLL load failed");
    FN(retro_api_version);FN(retro_set_environment);FN(retro_set_video_refresh);FN(retro_set_audio_sample);FN(retro_set_audio_sample_batch);FN(retro_set_input_poll);FN(retro_set_input_state);FN(retro_init);FN(retro_deinit);FN(retro_load_game);FN(retro_unload_game);FN(retro_run);FN(retro_get_memory_data);FN(retro_get_memory_size);FN(retro_get_system_av_info);FN(retro_get_system_info);FN(retro_reset);FN(retro_serialize_size);FN(retro_serialize);FN(retro_unserialize);
    if(retro_api_version()!=RETRO_API_VERSION)throw std::runtime_error("ABI mismatch");
    retro_set_environment(environment);retro_set_video_refresh(video);retro_set_audio_sample(audio);retro_set_audio_sample_batch(audioBatch);retro_set_input_poll(poll);retro_set_input_state(input);retro_init();
    std::ifstream rom(fs::path(argv[2]),std::ios::binary|std::ios::ate);
    auto size=rom.tellg();if(size<=0||size>32*1024*1024)throw std::runtime_error("ROM size invalid");
    std::vector<char> bytes(static_cast<size_t>(size));rom.seekg(0);if(!rom.read(bytes.data(),size))throw std::runtime_error("ROM read failed");
    auto utf8=fs::path(argv[2]).u8string();
    retro_system_info info{};retro_get_system_info(&info);
    retro_game_info game{utf8.c_str(),info.need_fullpath?nullptr:bytes.data(),info.need_fullpath?0:bytes.size(),nullptr};
    if(!retro_load_game(&game))throw std::runtime_error("core rejected ROM");
    auto save=fs::path(argv[3]);
    auto restore=[&]{
      if(!fs::exists(save))return;
      auto n=retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);auto p=retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
      auto stored=fs::file_size(save);
      bool autodetectCompatible=n==131072&&(stored==512||stored==8192||stored==32768||stored==65536);
      if(!p||!n||(stored!=n&&!autodetectCompatible))throw std::runtime_error("save size mismatch; original preserved");
      std::ifstream in(save,std::ios::binary);if(!in.read(static_cast<char*>(p),stored))throw std::runtime_error("save restore failed");
    };
    restore();
    auto state=save;state+=L".state";
    auto commitBytes=[](const fs::path& target,const void* data,size_t n){
      auto tmp=target;tmp+=L".tmp";
      std::ofstream out(tmp,std::ios::binary|std::ios::trunc);
      out.write(static_cast<const char*>(data),n);out.close();
      if(!out||!MoveFileExW(tmp.c_str(),target.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH))
        throw std::runtime_error("atomic save commit failed");
    };
    auto persist=[&](bool snapshot){
      auto n=retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);auto p=retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
      if(p&&n){commitBytes(save,p,n);fprintf(stderr,"SRAM_COMMITTED bytes=%zu\n",n);}
      if(snapshot){
        auto nstate=retro_serialize_size();
        if(!nstate||nstate>64*1024*1024)throw std::runtime_error("snapshot size invalid");
        std::vector<uint8_t> bytes(nstate);
        if(!retro_serialize(bytes.data(),bytes.size()))throw std::runtime_error("snapshot serialization failed");
        commitBytes(state,bytes.data(),bytes.size());
        fprintf(stderr,"CHECKPOINT_COMMITTED bytes=%zu\n",bytes.size());
      }
    };
    if(resume){
      auto n=fs::exists(state)?fs::file_size(state):0;
      if(!n||n>64*1024*1024)throw std::runtime_error("resume snapshot missing or incompatible");
      std::vector<uint8_t> bytes(n);std::ifstream in(state,std::ios::binary);
      if(!in.read(reinterpret_cast<char*>(bytes.data()),n)||!retro_unserialize(bytes.data(),n))
        throw std::runtime_error("resume snapshot rejected");
      fprintf(stderr,"CHECKPOINT_RESTORED bytes=%zu\n",n);
    }
    retro_system_av_info av{};retro_get_system_av_info(&av);
    if(av.timing.fps<30||av.timing.fps>120)throw std::runtime_error("invalid core fps");
    if(!smoke){
      if(FAILED(GameInputCreate(&gameInput)))fprintf(stderr,"GAMEINPUT_UNAVAILABLE\n");
      else fprintf(stderr,"GAMEINPUT_READY\n");
      fprintf(stderr,"AUDIO_%s\n",output.open(static_cast<unsigned>(av.timing.sample_rate))?"READY":"UNAVAILABLE");
    }
    _setmode(_fileno(stdout),_O_BINARY);
    auto next=std::chrono::steady_clock::now();
    std::array<unsigned,5> matches{}, freshFrames{};std::array<uint32_t,5> lastColors{};
    unsigned count=0;double activeSeconds=0;
    // Native formats may expand a five-bit GBA channel to 248, 250 or 255.
    // Require the expected dominant channel and zero in both other channels.
    auto isColor=[](uint32_t c,bool green){
      return green?((c&0xff00)>=0xf800&&(c&0xff00ff)==0):((c&0xff0000)>=0xf80000&&(c&0xffff)==0);
    };
    while(smoke?count<300:!quitting){
      if(!smoke){
        commands();if(quitting)break;
        if(checkpointRequested){checkpointRequested=false;persist(true);}
        if(restartRequested){restartRequested=false;persist(false);retro_reset();keyboard=pad=0;output.silence();resetClock=true;fprintf(stderr,"SESSION_RESTARTED\n");}
        if(paused){std::this_thread::sleep_for(std::chrono::milliseconds(10));continue;}
        if(resetClock){resetClock=false;next=std::chrono::steady_clock::now();}
      }
      else if(count%60==0){
        unsigned phase=count/60;
        uint16_t mask=(phase==1||phase==3||phase==4)?bit(RETRO_DEVICE_ID_JOYPAD_A):0;
        unsigned char cmd[4]={'I',static_cast<unsigned char>(phase!=4),static_cast<unsigned char>(mask),static_cast<unsigned char>(mask>>8)};
        applyCommand(cmd);
      }
      auto tick=std::chrono::steady_clock::now();
      fresh=false;retro_run();count++;
      if(fresh){
        auto color=frame[0]&0xffffff;
        if(smoke){
          unsigned phase=(count-1)/60;
          ++freshFrames[phase];lastColors[phase]=color;
          if((count-1)%60>=10&&isColor(color,phase==1||phase==3))++matches[phase];
        }
        if(!smoke&&(fwrite(frame.data(),sizeof(uint32_t),frame.size(),stdout)!=frame.size()||fflush(stdout)!=0))throw std::runtime_error("frame pipe closed");
      }
      if(!smoke){next+=std::chrono::duration_cast<std::chrono::steady_clock::duration>(std::chrono::duration<double>(1.0/av.timing.fps));std::this_thread::sleep_until(next);activeSeconds+=std::chrono::duration<double>(std::chrono::steady_clock::now()-tick).count();}
    }
    if(smoke){
      bool pass=audioFrames>0;
      for(unsigned p=0;p<5;++p){
        fprintf(stderr,"MGBA_SMOKE_PHASE phase=%u fresh=%u matches=%u last_rgb=%06x\n",p,freshFrames[p],matches[p],static_cast<unsigned>(lastColors[p]));
        pass=pass&&matches[p]>=20;
      }
      fprintf(stderr,"MGBA_SMOKE_AUDIO frames=%llu pixel_format=%u\n",static_cast<unsigned long long>(audioFrames),pixel);
      if(!pass)throw std::runtime_error("fixture input transition or audio callback failed");
    }
    if(!smoke){
      persist(true);
      fprintf(stderr,"SESSION_METRICS frames=%u audio_frames=%llu active_seconds=%.3f fps=%.2f\n",count,static_cast<unsigned long long>(audioFrames),activeSeconds,activeSeconds>0?count/activeSeconds:0);
    }
    retro_unload_game();retro_deinit();FreeLibrary(dll);
    if(gameInput)gameInput->Release();
    if(smoke)fprintf(stderr,"MGBA_SMOKE_PASS frames=%u red=1 input_green=1 release_red=1 focus_release_red=1 audio_frames=%llu\n",count,static_cast<unsigned long long>(audioFrames));
    return 0;
  }catch(const std::exception& e){fprintf(stderr,"MGBA_HOST_ERROR: %s\n",e.what());return 1;}
}
