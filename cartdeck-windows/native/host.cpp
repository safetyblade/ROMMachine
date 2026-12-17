// Experimental isolated libretro host. No external ROM or BIOS bundled.
#include <windows.h>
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
static void audio(int16_t,int16_t){}
static size_t audioBatch(const int16_t*,size_t n){return n;}
static void poll(){}
static int16_t input(unsigned,unsigned,unsigned,unsigned){return 0;}
template<class T> T symbol(HMODULE dll,const char* name){auto p=GetProcAddress(dll,name);if(!p)throw std::runtime_error(name);return reinterpret_cast<T>(p);}
#define FN(n) auto n=symbol<decltype(&::n)>(dll,#n)
static bool stopRequested(){DWORD n=0;auto h=GetStdHandle(STD_INPUT_HANDLE);if(!PeekNamedPipe(h,nullptr,0,nullptr,&n,nullptr))return true;return n>0;}
int wmain(int argc,wchar_t** argv){
  try{
    if(argc!=4&&argc!=5)throw std::runtime_error("usage: host core.dll game.gba save.sav [--smoke]");
    bool smoke=argc==5&&std::wstring(argv[4])==L"--smoke";
    auto dll=LoadLibraryW(argv[1]);if(!dll)throw std::runtime_error("core DLL load failed");
    FN(retro_api_version);FN(retro_set_environment);FN(retro_set_video_refresh);FN(retro_set_audio_sample);FN(retro_set_audio_sample_batch);FN(retro_set_input_poll);FN(retro_set_input_state);FN(retro_init);FN(retro_deinit);FN(retro_load_game);FN(retro_unload_game);FN(retro_run);FN(retro_get_memory_data);FN(retro_get_memory_size);FN(retro_get_system_av_info);FN(retro_get_system_info);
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
      if(!p||!n||fs::file_size(save)!=n)throw std::runtime_error("save size mismatch; original preserved");
      std::ifstream in(save,std::ios::binary);if(!in.read(static_cast<char*>(p),n))throw std::runtime_error("save restore failed");
    };
    restore();
    retro_system_av_info av{};retro_get_system_av_info(&av);
    if(av.timing.fps<30||av.timing.fps>120)throw std::runtime_error("invalid core fps");
    _setmode(_fileno(stdout),_O_BINARY);
    auto next=std::chrono::steady_clock::now();bool red=false;unsigned count=0;
    while(smoke?count<120:!stopRequested()){
      fresh=false;retro_run();count++;
      if(fresh){
        red=red||std::any_of(frame.begin(),frame.end(),[](uint32_t c){return (c&0xffffff)==0xff0000;});
        if(!smoke&&(fwrite(frame.data(),sizeof(uint32_t),frame.size(),stdout)!=frame.size()||fflush(stdout)!=0))throw std::runtime_error("frame pipe closed");
      }
      if(!smoke){next+=std::chrono::duration_cast<std::chrono::steady_clock::duration>(std::chrono::duration<double>(1.0/av.timing.fps));std::this_thread::sleep_until(next);}
    }
    if(smoke&&!red)throw std::runtime_error("fixture did not render red");
    if(!smoke){
      auto n=retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);auto p=retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
      if(p&&n){auto tmp=save;tmp+=L".tmp";std::ofstream out(tmp,std::ios::binary|std::ios::trunc);out.write(static_cast<const char*>(p),n);out.close();if(!out||!MoveFileExW(tmp.c_str(),save.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH))throw std::runtime_error("save commit failed");}
    }
    retro_unload_game();retro_deinit();FreeLibrary(dll);
    if(smoke)fprintf(stderr,"MGBA_SMOKE_PASS frames=%u red=1\n",count);
    return 0;
  }catch(const std::exception& e){fprintf(stderr,"MGBA_HOST_ERROR: %s\n",e.what());return 1;}
}
