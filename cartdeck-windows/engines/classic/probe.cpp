// Independent candidate libretro execution probe. Does not touch stable installer.
#include <windows.h>
#include <libretro.h>
#include <filesystem>
#include <fstream>
#include <vector>
#include <cstdio>
#include <cstdint>
#include <stdexcept>
#include <string>
#include <cstdlib>
#include <algorithm>
namespace fs=std::filesystem;
static retro_pixel_format format=RETRO_PIXEL_FORMAT_0RGB1555;
struct Receipt {unsigned frames=0,w=0,h=0;uint32_t center=0;uint64_t audio=0,hash=0;};
static Receipt receipt;
static const char* directory=".";
static bool env(unsigned cmd,void* data){
  switch(cmd){
  case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
    format=*static_cast<retro_pixel_format*>(data);
    return format==RETRO_PIXEL_FORMAT_RGB565||format==RETRO_PIXEL_FORMAT_XRGB8888||format==RETRO_PIXEL_FORMAT_0RGB1555;
  case RETRO_ENVIRONMENT_GET_CAN_DUPE:*static_cast<bool*>(data)=false;return true;
  case RETRO_ENVIRONMENT_GET_OVERSCAN:*static_cast<bool*>(data)=false;return true;
  case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
  case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:*static_cast<const char**>(data)=directory;return true;
  case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION:*static_cast<unsigned*>(data)=0;return true;
  case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:*static_cast<bool*>(data)=false;return true;
  case RETRO_ENVIRONMENT_GET_VARIABLE:static_cast<retro_variable*>(data)->value=nullptr;return false;
  case RETRO_ENVIRONMENT_SET_VARIABLES:
  case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
  case RETRO_ENVIRONMENT_SET_GEOMETRY:
  case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME:
  case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO:return true;
  default:return false;
  }
}
static void video(const void* data,unsigned w,unsigned h,size_t pitch){
  if(!data||!w||!h||w>2048||h>2048)return;
  unsigned bpp=format==RETRO_PIXEL_FORMAT_XRGB8888?4:2;
  if(pitch<w*bpp)return;
  auto rgb=[&](unsigned x,unsigned y){
    auto row=static_cast<const uint8_t*>(data)+y*pitch;
    if(bpp==4)return reinterpret_cast<const uint32_t*>(row)[x]&0xffffffu;
    auto p=reinterpret_cast<const uint16_t*>(row)[x];
    unsigned r=((p>>(format==RETRO_PIXEL_FORMAT_RGB565?11:10))&31)*255/31;
    unsigned g=((p>>5)&(format==RETRO_PIXEL_FORMAT_RGB565?63:31))*255/(format==RETRO_PIXEL_FORMAT_RGB565?63:31);
    return static_cast<uint32_t>((r<<16)|(g<<8)|((p&31)*255/31));
  };
  receipt.frames++;receipt.w=w;receipt.h=h;receipt.center=rgb(w/2,h/2);
  uint64_t hash=1469598103934665603ull;
  for(unsigned y=0;y<h;y+=4)for(unsigned x=0;x<w;x+=4){hash^=rgb(x,y);hash*=1099511628211ull;}
  receipt.hash=hash;
}
static void audio(int16_t,int16_t){++receipt.audio;}
static size_t batch(const int16_t*,size_t n){receipt.audio+=n;return n;}
static void poll(){}
static int16_t input(unsigned,unsigned,unsigned,unsigned){return 0;}
template<class T> T symbol(HMODULE dll,const char* name){
  auto p=GetProcAddress(dll,name);if(!p)throw std::runtime_error(name);return reinterpret_cast<T>(p);
}
#define FN(n) auto n=symbol<decltype(&::n)>(dll,#n)
static Receipt execute(const fs::path& core,const fs::path& game){
  receipt={};format=RETRO_PIXEL_FORMAT_0RGB1555;
  auto dll=LoadLibraryW(core.c_str());if(!dll)throw std::runtime_error("LoadLibrary failed");
  FN(retro_api_version);FN(retro_get_system_info);FN(retro_set_environment);FN(retro_set_video_refresh);
  FN(retro_set_audio_sample);FN(retro_set_audio_sample_batch);FN(retro_set_input_poll);FN(retro_set_input_state);
  FN(retro_init);FN(retro_load_game);FN(retro_set_controller_port_device);FN(retro_run);FN(retro_unload_game);FN(retro_deinit);
  if(retro_api_version()!=RETRO_API_VERSION)throw std::runtime_error("libretro ABI mismatch");
  retro_set_environment(env);retro_set_video_refresh(video);retro_set_audio_sample(audio);
  retro_set_audio_sample_batch(batch);retro_set_input_poll(poll);retro_set_input_state(input);retro_init();
  retro_system_info info{};retro_get_system_info(&info);
  std::ifstream stream(game,std::ios::binary|std::ios::ate);auto length=stream.tellg();
  if(length<=0||length>32*1024*1024)throw std::runtime_error("fixture read size invalid");
  std::vector<char> bytes(static_cast<size_t>(length));stream.seekg(0);
  if(!stream.read(bytes.data(),length))throw std::runtime_error("fixture read failed");
  auto path=game.u8string();retro_game_info rom{path.c_str(),info.need_fullpath?nullptr:bytes.data(),info.need_fullpath?0:bytes.size(),nullptr};
  if(!retro_load_game(&rom))throw std::runtime_error("core rejected fixture");
  retro_set_controller_port_device(0,RETRO_DEVICE_JOYPAD);
  for(int i=0;i<180;++i)retro_run();
  retro_unload_game();retro_deinit();FreeLibrary(dll);
  return receipt;
}
int wmain(int argc,wchar_t** argv){
  try {
    if(argc!=5)throw std::runtime_error("usage: probe core.dll system fixture0 fixture1");
    auto a=execute(fs::absolute(argv[1]),fs::absolute(argv[3]));
    auto b=execute(fs::absolute(argv[1]),fs::absolute(argv[4]));
    auto distance=[](uint32_t a,uint32_t b){
      int d=0;for(unsigned s:{0u,8u,16u})d+=std::abs(int((a>>s)&255)-int((b>>s)&255));return d;
    };
    std::fprintf(stderr,"CLASSIC_GUEST_SAMPLE system=%ls first=%06x second=%06x frames=%u/%u geometry=%ux%u audio=%llu/%llu\n",argv[2],a.center,b.center,a.frames,b.frames,a.w,a.h,(unsigned long long)a.audio,(unsigned long long)b.audio);
    if(a.frames<30||b.frames<30||!a.audio||!b.audio||a.w!=b.w||a.h!=b.h||a.hash==b.hash||distance(a.center,b.center)<60)
      throw std::runtime_error("paired guest palette evidence failed");
    std::printf("CLASSIC_GUEST_PASS system=%ls geometry=%ux%u frames=%u/%u audio=%llu/%llu palette_delta=%d\n",argv[2],a.w,a.h,a.frames,b.frames,(unsigned long long)a.audio,(unsigned long long)b.audio,distance(a.center,b.center));
    return 0;
  }catch(const std::exception& e){std::fprintf(stderr,"CLASSIC_GUEST_FAIL: %s\n",e.what());return 1;}
}
