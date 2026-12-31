#include <android/log.h>
#include <android/native_window_jni.h>
#include <dirent.h>
#include <jni.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstring>
#include <ctime>
#include <memory>
#include <mutex>
#include <optional>
#include <span>
#include <string>
#include <string_view>
#include <thread>
#include <vector>

#include "jni/AndroidCommon/AndroidCommon.h"

#include "AudioCommon/AudioCommon.h"
#include "Common/Event.h"
#include "Common/FileUtil.h"
#include "Common/WindowSystemInfo.h"
#include "Core/Boot/Boot.h"
#include "Core/Boot/BootManager.h"
#include "Core/Config/CheatSettings.h"
#include "Core/Config/GraphicsSettings.h"
#include "Core/Config/MainSettings.h"
#include "Core/Config/SYSCONFSettings.h"
#include "Core/Config/WiimoteSettings.h"
#include "Core/Core.h"
#include "Core/CoreTiming.h"
#include "Core/DolphinAnalytics.h"
#include "Core/HW/EXI/EXI_Device.h"
#include "Core/HW/GCPad.h"
#include "Core/HW/GCPadEmu.h"
#include "Core/HW/ProcessorInterface.h"
#include "Core/HW/SI/SI_Device.h"
#include "Core/HW/Wiimote.h"
#include "Core/HW/WiimoteEmu/ExtensionPort.h"
#include "Core/HW/WiimoteEmu/WiimoteEmu.h"
#include "Core/Host.h"
#include "Core/PowerPC/CPUCoreBase.h"
#include "Core/PowerPC/JitInterface.h"
#include "Core/PowerPC/PowerPC.h"
#include "Core/State.h"
#include "Core/System.h"
#include "InputCommon/ControllerEmu/ControlGroup/Attachments.h"
#include "InputCommon/ControllerEmu/ControlGroup/ControlGroup.h"
#include "InputCommon/ControllerEmu/ControllerEmu.h"
#include "InputCommon/ControllerInterface/ControllerInterface.h"
#include "InputCommon/InputConfig.h"
#include "UICommon/UICommon.h"
#include "VideoCommon/PerformanceMetrics.h"
#include "VideoCommon/Present.h"
#include "VideoCommon/Statistics.h"
#include "VideoCommon/VideoConfig.h"

namespace
{
constexpr const char* TAG = "ZeroGravityAndroid";

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

// Button bit indices matching MainActivity.kt
enum ZGButton : uint32_t
{
  BTN_A = 0,
  BTN_B = 1,
  BTN_X = 2,
  BTN_Y = 3,
  BTN_Z = 4,
  BTN_START = 5,
  BTN_L = 6,
  BTN_R = 7,
  BTN_DUP = 8,
  BTN_DDOWN = 9,
  BTN_DLEFT = 10,
  BTN_DRIGHT = 11,
};

std::atomic<uint32_t> g_buttons{0};
std::atomic<float> g_stick_x{0.0f};
std::atomic<float> g_stick_y{0.0f};
std::atomic<float> g_cstick_x{0.0f};
std::atomic<float> g_cstick_y{0.0f};
std::atomic<float> g_l_analog{0.0f};
std::atomic<float> g_r_analog{0.0f};

std::mutex g_surface_mutex;
std::condition_variable g_surface_cv;
ANativeWindow* g_window = nullptr;
int g_surface_width = 0;
int g_surface_height = 0;

Common::Event g_dispatch_event;
std::atomic<bool> g_initialized{false};
std::atomic<bool> g_running{false};
std::thread g_emu_host_thread;
std::string g_user_dir;
std::string g_gfx_backend = "Vulkan";
std::atomic<int> g_controller_profile{1};  // 0=GC pure, 1=GC+Wiimote, 2=Classic Controller
std::atomic<float> g_rumble_strength{0.0f};

class ZGRumbleDevice final : public ciface::Core::Device
{
public:
  class Motor final : public Output
  {
  public:
    std::string GetName() const override { return "Motor 0"; }
    void SetState(ControlState state) override
    {
      const float clamped = static_cast<float>(std::clamp(state, 0.0, 1.0));
      static bool logged_once = false;
      if (clamped > 0.05f && !logged_once)
      {
        logged_once = true;
        LOGI("ZGRumbleDevice: first non-zero rumble state=%.2f", clamped);
      }
      g_rumble_strength.store(clamped, std::memory_order_relaxed);
    }
  };

  ZGRumbleDevice() { AddOutput(new Motor()); }
  std::string GetName() const override { return "Device Sensors"; }
  std::string GetSource() const override { return "Android"; }
};
std::atomic<bool> g_perf_log_csv_enabled{false};
std::atomic<int> g_batt_temp_deci_c{0};
std::atomic<int> g_batt_pct{-1};
std::atomic<int> g_thermal_status{-1};
std::atomic<int> g_cpu_tid{0};
std::atomic<double> g_latest_fps{60.0};
std::atomic<double> g_latest_vps{60.0};
std::atomic<double> g_latest_speed_pct{100.0};
std::mutex g_error_mutex;
std::string g_last_error;

JavaVM* g_jvm = nullptr;
jclass g_content_bridge_cls = nullptr;
jmethodID g_cb_open_fd = nullptr;
jmethodID g_cb_get_size = nullptr;
jmethodID g_cb_get_name = nullptr;
jmethodID g_cb_delete = nullptr;

class ScopedJniEnv
{
public:
  ScopedJniEnv()
  {
    if (!g_jvm)
      return;
    const jint status = g_jvm->GetEnv(reinterpret_cast<void**>(&m_env), JNI_VERSION_1_6);
    if (status == JNI_EDETACHED)
    {
      if (g_jvm->AttachCurrentThread(&m_env, nullptr) == JNI_OK)
        m_attached = true;
      else
        m_env = nullptr;
    }
    else if (status != JNI_OK)
    {
      m_env = nullptr;
    }
  }

  ~ScopedJniEnv()
  {
    if (m_attached && g_jvm)
      g_jvm->DetachCurrentThread();
  }

  JNIEnv* Get() const { return m_env; }

private:
  JNIEnv* m_env = nullptr;
  bool m_attached = false;
};

void RecordNativeError(const std::string& msg)
{
  if (msg.empty())
    return;
  LOGE("[Host_Error] %s", msg.c_str());
  std::lock_guard<std::mutex> lock(g_error_mutex);
  g_last_error = msg;
}

std::vector<int> CollectEmulationThreadIds()
{
  std::vector<int> tids;
  const int cpu_tid = g_cpu_tid.load(std::memory_order_relaxed);
  if (cpu_tid > 0)
    tids.push_back(cpu_tid);

  DIR* dir = opendir("/proc/self/task");
  if (dir)
  {
    while (struct dirent* ent = readdir(dir))
    {
      if (ent->d_name[0] < '0' || ent->d_name[0] > '9')
        continue;
      const int tid = std::atoi(ent->d_name);
      if (tid <= 0)
        continue;
      char comm_path[128];
      std::snprintf(comm_path, sizeof(comm_path), "/proc/self/task/%d/comm", tid);
      std::FILE* fp = std::fopen(comm_path, "r");
      if (!fp)
        continue;
      char comm[64] = {};
      if (std::fgets(comm, sizeof(comm), fp))
      {
        if (std::strstr(comm, "CPU thread") || std::strstr(comm, "Video thread"))
        {
          if (std::find(tids.begin(), tids.end(), tid) == tids.end())
            tids.push_back(tid);
        }
      }
      std::fclose(fp);
    }
    closedir(dir);
  }
  return tids;
}

void ReadProcStatus(int& rss_mb, int& threads)
{
  rss_mb = 0;
  threads = 0;
  std::FILE* fp = std::fopen("/proc/self/status", "r");
  if (!fp)
    return;
  char line[256];
  while (std::fgets(line, sizeof(line), fp))
  {
    if (std::strncmp(line, "VmRSS:", 6) == 0)
    {
      long kb = 0;
      if (std::sscanf(line + 6, "%ld", &kb) == 1)
        rss_mb = static_cast<int>(kb / 1024);
    }
    else if (std::strncmp(line, "Threads:", 8) == 0)
    {
      int t = 0;
      if (std::sscanf(line + 8, "%d", &t) == 1)
        threads = t;
    }
  }
  std::fclose(fp);
}

double GetProcessCpuSeconds()
{
  struct rusage ru{};
  if (getrusage(RUSAGE_SELF, &ru) != 0)
    return 0.0;
  const double u = static_cast<double>(ru.ru_utime.tv_sec) + ru.ru_utime.tv_usec * 1e-6;
  const double s = static_cast<double>(ru.ru_stime.tv_sec) + ru.ru_stime.tv_usec * 1e-6;
  return u + s;
}

inline double BtnVal(ZGButton btn)
{
  return (g_buttons.load(std::memory_order_relaxed) & (1u << btn)) ? 1.0 : 0.0;
}

std::optional<ControlState> GCPadOverride(const std::string_view group,
                                          const std::string_view control, ControlState)
{
  if (group == "Buttons")
  {
    if (control == "A") return BtnVal(BTN_A);
    if (control == "B") return BtnVal(BTN_B);
    if (control == "X") return BtnVal(BTN_X);
    if (control == "Y") return BtnVal(BTN_Y);
    if (control == "Z") return BtnVal(BTN_Z);
    if (control == "Start" || control == "START") return BtnVal(BTN_START);
  }
  else if (group == "D-Pad")
  {
    if (control == "Up") return BtnVal(BTN_DUP);
    if (control == "Down") return BtnVal(BTN_DDOWN);
    if (control == "Left") return BtnVal(BTN_DLEFT);
    if (control == "Right") return BtnVal(BTN_DRIGHT);
  }
  else if (group == "Triggers")
  {
    if (control == "L") return BtnVal(BTN_L);
    if (control == "R") return BtnVal(BTN_R);
    if (control == "L-Analog")
      return std::max(BtnVal(BTN_L), static_cast<double>(g_l_analog.load(std::memory_order_relaxed)));
    if (control == "R-Analog")
      return std::max(BtnVal(BTN_R), static_cast<double>(g_r_analog.load(std::memory_order_relaxed)));
  }
  else if (group == "Main Stick")
  {
    if (control == "X")
    {
      double v = g_stick_x.load(std::memory_order_relaxed);
      return v;
    }
    if (control == "Y")
    {
      double v = g_stick_y.load(std::memory_order_relaxed);
      return v;
    }
  }
  else if (group == "C-Stick")
  {
    if (control == "X") return static_cast<double>(g_cstick_x.load(std::memory_order_relaxed));
    if (control == "Y") return static_cast<double>(g_cstick_y.load(std::memory_order_relaxed));
  }
  return std::nullopt;
}

std::optional<ControlState> WiimoteOverride(const std::string_view group,
                                            const std::string_view control, ControlState)
{
  if (group == "Buttons")
  {
    if (control == "A") return BtnVal(BTN_A);
    if (control == "B") return BtnVal(BTN_B);
    if (control == "1") return BtnVal(BTN_X);
    if (control == "2") return BtnVal(BTN_Y);
    if (control == "+") return BtnVal(BTN_START);
    if (control == "-") return BtnVal(BTN_Z);
  }
  else if (group == "D-Pad")
  {
    if (control == "Up") return BtnVal(BTN_DUP);
    if (control == "Down") return BtnVal(BTN_DDOWN);
    if (control == "Left") return BtnVal(BTN_DLEFT);
    if (control == "Right") return BtnVal(BTN_DRIGHT);
  }
  return std::nullopt;
}

std::optional<ControlState> ClassicOverride(const std::string_view group,
                                            const std::string_view control, ControlState)
{
  if (group == "Buttons")
  {
    if (control == "A") return BtnVal(BTN_A);
    if (control == "B") return BtnVal(BTN_B);
    if (control == "X") return BtnVal(BTN_X);
    if (control == "Y") return BtnVal(BTN_Y);
    if (control == "ZR") return BtnVal(BTN_Z);
    if (control == "+") return BtnVal(BTN_START);
  }
  else if (group == "D-Pad")
  {
    if (control == "Up") return BtnVal(BTN_DUP);
    if (control == "Down") return BtnVal(BTN_DDOWN);
    if (control == "Left") return BtnVal(BTN_DLEFT);
    if (control == "Right") return BtnVal(BTN_DRIGHT);
  }
  else if (group == "Triggers")
  {
    if (control == "L") return BtnVal(BTN_L);
    if (control == "R") return BtnVal(BTN_R);
    if (control == "L-Analog")
      return std::max(BtnVal(BTN_L), static_cast<double>(g_l_analog.load(std::memory_order_relaxed)));
    if (control == "R-Analog")
      return std::max(BtnVal(BTN_R), static_cast<double>(g_r_analog.load(std::memory_order_relaxed)));
  }
  else if (group == "Left Stick")
  {
    if (control == "X") return static_cast<double>(g_stick_x.load(std::memory_order_relaxed));
    if (control == "Y") return static_cast<double>(g_stick_y.load(std::memory_order_relaxed));
  }
  else if (group == "Right Stick")
  {
    if (control == "X") return static_cast<double>(g_cstick_x.load(std::memory_order_relaxed));
    if (control == "Y") return static_cast<double>(g_cstick_y.load(std::memory_order_relaxed));
  }
  return std::nullopt;
}

void ApplyControllerProfile(int profile)
{
  const int p = std::clamp(profile, 0, 2);
  g_controller_profile.store(p, std::memory_order_relaxed);

  const auto si_dev = (p == 2) ? SerialInterface::SIDevices::SIDEVICE_NONE
                               : SerialInterface::SIDevices::SIDEVICE_GC_CONTROLLER;
  const auto wm_src = (p == 0) ? WiimoteSource::None : WiimoteSource::Emulated;
  const u32 ext_num = (p == 2) ? static_cast<u32>(WiimoteEmu::ExtensionNumber::CLASSIC)
                               : static_cast<u32>(WiimoteEmu::ExtensionNumber::NONE);

  Config::SetBaseOrCurrent(Config::GetInfoForSIDevice(0), si_dev);
  Config::SetBaseOrCurrent(Config::WIIMOTE_1_SOURCE, wm_src);

  if (auto* wm_cfg = Wiimote::GetConfig())
  {
    if (auto* wm_base = wm_cfg->GetController(0))
    {
      auto* wm_emu = static_cast<WiimoteEmu::Wiimote*>(wm_base);
      if (auto* grp = wm_emu->GetWiimoteGroup(WiimoteEmu::WiimoteGroup::Attachments))
      {
        auto* att = static_cast<ControllerEmu::Attachments*>(grp);
        att->SetSelectedAttachment(ext_num);
        const auto& list = att->GetAttachmentList();
        const auto classic_idx = static_cast<std::size_t>(WiimoteEmu::ExtensionNumber::CLASSIC);
        if (classic_idx < list.size() && list[classic_idx])
        {
          list[classic_idx]->SetInputOverrideFunction(ClassicOverride);
        }
      }
    }
  }
  LOGI("ApplyControllerProfile: profile=%d (si=%d, wm1=%d, ext=%u)",
       p, static_cast<int>(si_dev), static_cast<int>(wm_src), ext_num);
}

std::string JStringToStd(JNIEnv* env, jstring jstr)
{
  if (!jstr)
    return {};
  const char* chars = env->GetStringUTFChars(jstr, nullptr);
  if (!chars)
    return {};
  std::string out(chars);
  env->ReleaseStringUTFChars(jstr, chars);
  return out;
}
}  // namespace

// --- Host callbacks required by Dolphin core ---
std::vector<std::string> Host_GetPreferredLocales() { return {}; }
void Host_PPCSymbolsChanged() {}
void Host_PPCBreakpointsChanged() {}
bool Host_UIBlocksControllerState() { return false; }
void Host_Message(const HostMessageID id)
{
  if (id == HostMessageID::WMUserJobDispatch)
    g_dispatch_event.Set();
  else if (id == HostMessageID::WMUserStop)
    g_running.store(false);
}
void Host_UpdateTitle(const std::string& title) { LOGI("[title] %s", title.c_str()); }
void Host_UpdateDisasmDialog() {}
void Host_JitCacheInvalidation() {}
void Host_JitProfileDataWiped() {}
void Host_RequestRenderWindowSize(int, int) {}
void Host_RefreshDSPDebuggerWindow() {}
bool Host_RendererHasFocus() { return true; }
bool Host_RendererIsFullscreen() { return true; }
bool Host_RendererHasFullFocus() { return true; }
void Host_YieldToUI() {}
void Host_TitleChanged() {}
void Host_UpdateDiscordClientID(const std::string&) {}
bool Host_UpdateDiscordPresenceRaw(const std::string&, const std::string&, const std::string&,
                                   const std::string&, const std::string&, const std::string&,
                                   int64_t, int64_t, int, int)
{
  return false;
}
bool Host_TASInputHasFocus() { return false; }
std::unique_ptr<GBAHostInterface> Host_CreateGBAHost(std::weak_ptr<HW::GBA::Core>)
{
  return nullptr;
}
void Host_UpdateProgressDialog(const char*, int, int) {}
void Host_Error(const std::string& msg)
{
  RecordNativeError(msg);
}

// --- AndroidCommon SAF overrides (zero-copy content:// support via ContentBridge.kt) ---
int OpenAndroidContent(std::string_view uri, std::string_view mode)
{
  ScopedJniEnv scoped;
  JNIEnv* env = scoped.Get();
  if (!env || !g_content_bridge_cls || !g_cb_open_fd)
    return -1;
  std::string uri_s(uri);
  std::string mode_s(mode);
  jstring j_uri = env->NewStringUTF(uri_s.c_str());
  jstring j_mode = env->NewStringUTF(mode_s.c_str());
  jint fd = env->CallStaticIntMethod(g_content_bridge_cls, g_cb_open_fd, j_uri, j_mode);
  if (env->ExceptionCheck())
  {
    env->ExceptionClear();
    fd = -1;
  }
  env->DeleteLocalRef(j_uri);
  env->DeleteLocalRef(j_mode);
  return static_cast<int>(fd);
}

bool DeleteAndroidContent(std::string_view uri)
{
  ScopedJniEnv scoped;
  JNIEnv* env = scoped.Get();
  if (!env || !g_content_bridge_cls || !g_cb_delete)
    return false;
  std::string uri_s(uri);
  jstring j_uri = env->NewStringUTF(uri_s.c_str());
  jboolean res = env->CallStaticBooleanMethod(g_content_bridge_cls, g_cb_delete, j_uri);
  if (env->ExceptionCheck())
  {
    env->ExceptionClear();
    res = JNI_FALSE;
  }
  env->DeleteLocalRef(j_uri);
  return res != JNI_FALSE;
}

jlong GetAndroidContentSizeAndIsDirectory(std::string_view uri)
{
  ScopedJniEnv scoped;
  JNIEnv* env = scoped.Get();
  if (!env || !g_content_bridge_cls || !g_cb_get_size)
    return -1;
  std::string uri_s(uri);
  jstring j_uri = env->NewStringUTF(uri_s.c_str());
  jlong res = env->CallStaticLongMethod(g_content_bridge_cls, g_cb_get_size, j_uri);
  if (env->ExceptionCheck())
  {
    env->ExceptionClear();
    res = -1;
  }
  env->DeleteLocalRef(j_uri);
  return res;
}

std::string GetAndroidContentDisplayName(std::string_view uri)
{
  ScopedJniEnv scoped;
  JNIEnv* env = scoped.Get();
  if (!env || !g_content_bridge_cls || !g_cb_get_name)
    return {};
  std::string uri_s(uri);
  jstring j_uri = env->NewStringUTF(uri_s.c_str());
  auto j_res = static_cast<jstring>(
      env->CallStaticObjectMethod(g_content_bridge_cls, g_cb_get_name, j_uri));
  env->DeleteLocalRef(j_uri);
  if (env->ExceptionCheck())
  {
    env->ExceptionClear();
    return {};
  }
  if (!j_res)
    return {};
  std::string out = JStringToStd(env, j_res);
  env->DeleteLocalRef(j_res);
  return out;
}

std::vector<std::string> GetAndroidContentChildNames(std::string_view)
{
  return {};
}

std::vector<std::string> DoFileSearchAndroidContent(std::string_view,
                                                    std::span<const std::string_view>,
                                                    bool)
{
  return {};
}

extern "C" {

// Override libandroidcommon's JNI_OnLoad so it does not require org.dolphinemu.* Java classes.
JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*)
{
  g_jvm = vm;
  LOGI("JNI_OnLoad (ZeroGravityAndroid)");
  return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeInit(JNIEnv* env, jobject, jstring j_user_dir,
                                                jstring j_sys_dir, jstring j_gfx_backend,
                                                jboolean j_enable_audio)
{
  if (g_initialized.exchange(true))
    return;

  if (jclass local_cb = env->FindClass("com/zerogravity/android/ContentBridge"))
  {
    g_content_bridge_cls = static_cast<jclass>(env->NewGlobalRef(local_cb));
    g_cb_open_fd = env->GetStaticMethodID(g_content_bridge_cls, "openFd",
                                          "(Ljava/lang/String;Ljava/lang/String;)I");
    g_cb_get_size = env->GetStaticMethodID(g_content_bridge_cls, "getSizeAndIsDirectory",
                                           "(Ljava/lang/String;)J");
    g_cb_get_name = env->GetStaticMethodID(g_content_bridge_cls, "getDisplayName",
                                           "(Ljava/lang/String;)Ljava/lang/String;");
    g_cb_delete = env->GetStaticMethodID(g_content_bridge_cls, "delete",
                                         "(Ljava/lang/String;)Z");
    env->DeleteLocalRef(local_cb);
    LOGI("ContentBridge JNI methods cached for zero-copy SAF");
  }
  else
  {
    if (env->ExceptionCheck())
      env->ExceptionClear();
    LOGW("ContentBridge class not found; SAF content:// disabled");
  }

  const std::string user_dir = JStringToStd(env, j_user_dir);
  g_user_dir = user_dir;
  const std::string sys_dir = JStringToStd(env, j_sys_dir);
  const std::string requested_gfx = JStringToStd(env, j_gfx_backend);
  if (!requested_gfx.empty())
    g_gfx_backend = requested_gfx;
  const std::string audio_backend = j_enable_audio ? std::string(BACKEND_CUBEB) : std::string(BACKEND_NULLSOUND);

  LOGI("nativeInit user_dir=%s sys_dir=%s gfx=%s audio=%s",
       user_dir.c_str(), sys_dir.c_str(), g_gfx_backend.c_str(), audio_backend.c_str());

  File::SetSysDirectory(sys_dir);
  DolphinAnalytics::AndroidSetGetValFunc([](std::string) { return std::string(); });
  UICommon::SetUserDirectory(user_dir);
  UICommon::CreateDirectories();
  UICommon::Init();

  Config::SetBaseOrCurrent(Config::MAIN_CPU_CORE, PowerPC::CPUCore::JITARM64);
  Config::SetBaseOrCurrent(Config::MAIN_GFX_BACKEND, g_gfx_backend);
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_BACKEND, audio_backend);
  Config::SetBaseOrCurrent(Config::MAIN_DSP_HLE, true);
  Config::SetBaseOrCurrent(Config::MAIN_CPU_THREAD, true);
  Config::SetBaseOrCurrent(Config::MAIN_FAST_DISC_SPEED, true);
  Config::SetBaseOrCurrent(Config::MAIN_SYNC_GPU, false);
  Config::SetBaseOrCurrent(Config::MAIN_SYNC_ON_SKIP_IDLE, true);
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_VOLUME, 100);
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_LATENCY, 60);
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_BUFFER_SIZE, 160);
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_FILL_GAPS, true);
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_PRESERVE_PITCH, true);
  Config::SetBaseOrCurrent(Config::MAIN_SLOT_A,
                           ExpansionInterface::EXIDeviceType::MemoryCardFolder);
  Config::SetBaseOrCurrent(Config::GFX_SHOW_FPS, true);
  Config::SetBaseOrCurrent(Config::GFX_EFB_SCALE, 1);
  Config::SetBaseOrCurrent(Config::GFX_BACKEND_MULTITHREADING, false);
  Config::SetBaseOrCurrent(Config::GFX_SHADER_CACHE, true);
  Config::SetBaseOrCurrent(Config::GFX_SHADER_COMPILATION_MODE,
                           ShaderCompilationMode::AsynchronousSkipRendering);
  Config::SetBaseOrCurrent(Config::GFX_SHADER_COMPILER_THREADS, 2);
  Config::SetBaseOrCurrent(Config::GFX_WAIT_FOR_SHADERS_BEFORE_STARTING, false);
  Config::SetBaseOrCurrent(Config::GFX_HACK_EFB_ACCESS_ENABLE, false);
  Config::SetBaseOrCurrent(Config::GFX_HACK_DEFER_EFB_COPIES, true);
  Config::SetBaseOrCurrent(Config::GFX_HACK_SKIP_EFB_COPY_TO_RAM, true);
  Config::SetBaseOrCurrent(Config::GFX_HACK_SKIP_XFB_COPY_TO_RAM, true);
  Config::SetBaseOrCurrent(Config::GFX_HACK_IMMEDIATE_XFB, true);
  Config::SetBaseOrCurrent(Config::GFX_FAST_DEPTH_CALC, true);
  Config::SetBaseOrCurrent(Config::GFX_HACK_FAST_TEXTURE_SAMPLING, true);
  Config::SetBaseOrCurrent(Config::GFX_HACK_EFB_EMULATE_FORMAT_CHANGES, false);
  Config::SetBaseOrCurrent(Config::GFX_ENHANCE_ARBITRARY_MIPMAP_DETECTION, false);
  Config::SetBaseOrCurrent(Config::GetInfoForSIDevice(0),
                           SerialInterface::SIDevices::SIDEVICE_GC_CONTROLLER);

  WindowSystemInfo init_wsi(WindowSystemType::Android, nullptr, nullptr, nullptr);
  g_controller_interface.Initialize(init_wsi);
  g_controller_interface.AddDevice(std::make_shared<ZGRumbleDevice>());
  Pad::Initialize();
  Wiimote::Initialize(Wiimote::InitializeMode::DO_NOT_WAIT_FOR_WIIMOTES);

  if (auto* pad_cfg = Pad::GetConfig())
  {
    if (auto* ctrl = pad_cfg->GetController(0))
    {
      ctrl->SetDefaultDevice("Android/0/Device Sensors");
      ctrl->SetInputOverrideFunction(GCPadOverride);
      auto* gc_emu = static_cast<GCPad*>(ctrl);
      if (auto* rumble = gc_emu->GetGroup(PadGroup::Rumble))
      {
        rumble->SetControlExpression(0, "`Android/0/Device Sensors:Motor 0`");
      }
      ctrl->UpdateReferences(g_controller_interface);
      LOGI("GCPad Port 1 InputOverride + Rumble installed");
    }
  }
  if (auto* wm_cfg = Wiimote::GetConfig())
  {
    if (auto* wm = wm_cfg->GetController(0))
    {
      wm->SetDefaultDevice("Android/0/Device Sensors");
      wm->SetInputOverrideFunction(WiimoteOverride);
      auto* wm_emu = static_cast<WiimoteEmu::Wiimote*>(wm);
      if (auto* rumble = wm_emu->GetWiimoteGroup(WiimoteEmu::WiimoteGroup::Rumble))
      {
        rumble->SetControlExpression(0, "`Android/0/Device Sensors:Motor 0`");
      }
      wm->UpdateReferences(g_controller_interface);
      LOGI("Wiimote 1 InputOverride + Rumble installed");
    }
  }
  ApplyControllerProfile(g_controller_profile.load(std::memory_order_relaxed));

  LOGI("Save root (Wii): %s", File::GetUserPath(D_WIIROOT_IDX).c_str());
  LOGI("nativeInit done (CPUCore=JITARM64, GFX=%s, Audio=%s)",
       g_gfx_backend.c_str(), audio_backend.c_str());
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeSetSurface(JNIEnv* env, jobject, jobject j_surface,
                                                      jint width, jint height)
{
  std::lock_guard<std::mutex> lock(g_surface_mutex);
  ANativeWindow* new_win = j_surface ? ANativeWindow_fromSurface(env, j_surface) : nullptr;
  if (new_win == g_window && width == g_surface_width && height == g_surface_height)
  {
    if (new_win)
      ANativeWindow_release(new_win);
    LOGI("nativeSetSurface: unchanged %p (%dx%d), skipping", g_window, width, height);
    return;
  }

  ANativeWindow* old_win = g_window;
  g_window = new_win;
  g_surface_width = new_win ? width : 0;
  g_surface_height = new_win ? height : 0;
  LOGI("nativeSetSurface: %p (%dx%d)", g_window, g_surface_width, g_surface_height);

  if (g_running.load() && g_presenter)
  {
    g_presenter->ChangeSurface(g_window);
  }
  if (old_win)
    ANativeWindow_release(old_win);
  g_surface_cv.notify_all();
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeSetButton(JNIEnv*, jobject, jint button_id,
                                                     jboolean pressed)
{
  if (button_id < 0 || button_id >= 32)
    return;
  const uint32_t mask = 1u << static_cast<uint32_t>(button_id);
  if (pressed)
    g_buttons.fetch_or(mask, std::memory_order_relaxed);
  else
    g_buttons.fetch_and(~mask, std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeSetStick(JNIEnv*, jobject, jfloat main_x, jfloat main_y,
                                                    jfloat c_x, jfloat c_y)
{
  g_stick_x.store(main_x, std::memory_order_relaxed);
  g_stick_y.store(main_y, std::memory_order_relaxed);
  g_cstick_x.store(c_x, std::memory_order_relaxed);
  g_cstick_y.store(c_y, std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeSetTriggers(JNIEnv*, jobject, jfloat l, jfloat r)
{
  g_l_analog.store(l, std::memory_order_relaxed);
  g_r_analog.store(r, std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeSetPaused(JNIEnv*, jobject, jboolean paused)
{
  if (!g_running.load())
    return;
  auto& system = Core::System::GetInstance();
  if (!Core::IsRunning(system))
    return;
  LOGI("nativeSetPaused: %s", paused ? "true" : "false");
  Core::SetState(system, paused ? Core::State::Paused : Core::State::Running);
}

JNIEXPORT jboolean JNICALL
Java_com_zerogravity_android_MainActivity_nativeSaveState(JNIEnv*, jobject, jint slot)
{
  if (!g_running.load() || slot < 1 || slot > 10)
    return JNI_FALSE;
  auto& system = Core::System::GetInstance();
  if (!Core::IsRunning(system))
    return JNI_FALSE;
  LOGI("nativeSaveState: slot=%d", static_cast<int>(slot));
  State::Save(system, static_cast<int>(slot));
  return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_zerogravity_android_MainActivity_nativeSaveStateSync(JNIEnv*, jobject, jint slot)
{
  if (!g_running.load() || slot < 1 || slot > 10)
    return JNI_FALSE;
  auto& system = Core::System::GetInstance();
  if (!Core::IsRunning(system))
    return JNI_FALSE;
  const int s = static_cast<int>(slot);
  LOGI("nativeSaveStateSync: slot=%d", s);
  Core::RunOnCPUThread(system, [&system, s]() { State::Save(system, s); });
  return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_zerogravity_android_MainActivity_nativeIsRunning(JNIEnv*, jobject)
{
  return g_running.load(std::memory_order_relaxed) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_zerogravity_android_MainActivity_nativeLoadState(JNIEnv*, jobject, jint slot)
{
  if (!g_running.load() || slot < 1 || slot > 10)
    return JNI_FALSE;
  auto& system = Core::System::GetInstance();
  if (!Core::IsRunning(system))
    return JNI_FALSE;
  if (State::GetUnixTimeOfSlot(static_cast<int>(slot)) == 0)
  {
    LOGW("nativeLoadState: slot=%d is empty", static_cast<int>(slot));
    return JNI_FALSE;
  }
  LOGI("nativeLoadState: slot=%d", static_cast<int>(slot));
  State::Load(system, static_cast<int>(slot));
  return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_zerogravity_android_MainActivity_nativeHasSaveState(JNIEnv*, jobject, jint slot)
{
  if (!g_running.load() || slot < 1 || slot > 10)
    return JNI_FALSE;
  return State::GetUnixTimeOfSlot(static_cast<int>(slot)) != 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeApplySettings(JNIEnv* env, jobject,
                                                              jstring j_gfx_backend,
                                                              jint efb_scale,
                                                              jint aspect_mode,
                                                              jboolean show_fps,
                                                              jint cpu_clock_pct,
                                                              jboolean vbi_skip,
                                                              jboolean gpu_tex_decode,
                                                              jint controller_profile,
                                                              jboolean audio_stretch,
                                                              jint audio_volume,
                                                              jint audio_latency_ms,
                                                              jint graphics_profile,
                                                              jint shader_mode,
                                                              jint anisotropy_level,
                                                              jboolean widescreen_hack,
                                                              jboolean vsync,
                                                              jboolean perf_log_csv,
                                                              jint msaa_level,
                                                              jboolean hires_textures,
                                                              jboolean cache_hires_textures,
                                                              jboolean enable_cheats)
{
  const std::string requested_gfx = JStringToStd(env, j_gfx_backend);
  if (requested_gfx == "Vulkan" || requested_gfx == "OGL")
    g_gfx_backend = requested_gfx;
  else
    g_gfx_backend = "Vulkan";

  const int clamped_scale = std::clamp(static_cast<int>(efb_scale), 1, 3);
  const int clamped_clock = std::clamp(static_cast<int>(cpu_clock_pct), 50, 150);
  const int clamped_vol = std::clamp(static_cast<int>(audio_volume), 0, 100);
  const int clamped_lat = std::clamp(static_cast<int>(audio_latency_ms), 20, 120);
  const int clamped_gfx_prof = std::clamp(static_cast<int>(graphics_profile), 0, 2);
  const int clamped_shader = std::clamp(static_cast<int>(shader_mode), 0, 2);
  const int clamped_aniso = std::clamp(static_cast<int>(anisotropy_level), 0, 4);
  const u32 msaa_samples = (msaa_level == 2) ? 4u : ((msaa_level == 1) ? 2u : 1u);

  g_perf_log_csv_enabled.store(static_cast<bool>(perf_log_csv), std::memory_order_relaxed);

  AspectMode aspect = AspectMode::ForceWide;
  bool widescreen = true;
  switch (aspect_mode)
  {
  case 0:
    aspect = AspectMode::Auto;
    widescreen = true;
    break;
  case 1:
    aspect = AspectMode::ForceWide;
    widescreen = true;
    break;
  case 2:
    aspect = AspectMode::ForceStandard;
    widescreen = false;
    break;
  case 3:
    aspect = AspectMode::Stretch;
    widescreen = true;
    break;
  default:
    aspect = AspectMode::ForceWide;
    widescreen = true;
    break;
  }

  ShaderCompilationMode sc_mode = ShaderCompilationMode::AsynchronousSkipRendering;
  switch (clamped_shader)
  {
  case 1:
    sc_mode = ShaderCompilationMode::AsynchronousUberShaders;
    break;
  case 2:
    sc_mode = ShaderCompilationMode::Synchronous;
    break;
  default:
    sc_mode = ShaderCompilationMode::AsynchronousSkipRendering;
    break;
  }

  // Graphics accuracy preset: 0=Performance, 1=Balanced, 2=Accuracy
  const bool efb_access = (clamped_gfx_prof == 2);
  const bool defer_efb = (clamped_gfx_prof != 2);
  const bool skip_efb_ram = (clamped_gfx_prof != 2);
  const bool skip_xfb_ram = (clamped_gfx_prof != 2);
  const bool imm_xfb = (clamped_gfx_prof != 2);
  const bool emu_fmt = (clamped_gfx_prof >= 1);

  Config::SetBaseOrCurrent(Config::MAIN_GFX_BACKEND, g_gfx_backend);
  Config::SetBaseOrCurrent(Config::GFX_PREFER_GLES, g_gfx_backend == "OGL");
  Config::SetBaseOrCurrent(Config::GFX_EFB_SCALE, clamped_scale);
  Config::SetBaseOrCurrent(Config::GFX_ASPECT_RATIO, aspect);
  Config::SetBaseOrCurrent(Config::SYSCONF_WIDESCREEN, widescreen);
  Config::SetBaseOrCurrent(Config::GFX_WIDESCREEN_HACK, static_cast<bool>(widescreen_hack));
  Config::SetBaseOrCurrent(Config::GFX_VSYNC, static_cast<bool>(vsync));
  Config::SetBaseOrCurrent(Config::GFX_SHOW_FPS, static_cast<bool>(show_fps));
  Config::SetBaseOrCurrent(Config::GFX_SHADER_COMPILATION_MODE, sc_mode);
  Config::SetBaseOrCurrent(Config::GFX_ENHANCE_MAX_ANISOTROPY,
                           static_cast<AnisotropicFilteringMode>(clamped_aniso));
  Config::SetBaseOrCurrent(Config::GFX_MSAA, msaa_samples);
  Config::SetBaseOrCurrent(Config::GFX_HIRES_TEXTURES, static_cast<bool>(hires_textures));
  Config::SetBaseOrCurrent(Config::GFX_CACHE_HIRES_TEXTURES, static_cast<bool>(cache_hires_textures));
  Config::SetBaseOrCurrent(Config::MAIN_ENABLE_CHEATS, static_cast<bool>(enable_cheats));
  Config::SetBaseOrCurrent(Config::MAIN_OVERCLOCK_ENABLE, clamped_clock != 100);
  Config::SetBaseOrCurrent(Config::MAIN_OVERCLOCK, static_cast<float>(clamped_clock) / 100.0f);
  Config::SetBaseOrCurrent(Config::GFX_HACK_VI_SKIP, static_cast<bool>(vbi_skip));
  Config::SetBaseOrCurrent(Config::GFX_ENABLE_GPU_TEXTURE_DECODING, static_cast<bool>(gpu_tex_decode));
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_FILL_GAPS, static_cast<bool>(audio_stretch));
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_PRESERVE_PITCH, static_cast<bool>(audio_stretch));
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_VOLUME, clamped_vol);
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_LATENCY, clamped_lat);
  Config::SetBaseOrCurrent(Config::MAIN_SLOT_A,
                           ExpansionInterface::EXIDeviceType::MemoryCardFolder);
  Config::SetBaseOrCurrent(Config::GFX_HACK_EFB_ACCESS_ENABLE, efb_access);
  Config::SetBaseOrCurrent(Config::GFX_HACK_DEFER_EFB_COPIES, defer_efb);
  Config::SetBaseOrCurrent(Config::GFX_HACK_SKIP_EFB_COPY_TO_RAM, skip_efb_ram);
  Config::SetBaseOrCurrent(Config::GFX_HACK_SKIP_XFB_COPY_TO_RAM, skip_xfb_ram);
  Config::SetBaseOrCurrent(Config::GFX_HACK_IMMEDIATE_XFB, imm_xfb);
  Config::SetBaseOrCurrent(Config::GFX_FAST_DEPTH_CALC, true);
  Config::SetBaseOrCurrent(Config::GFX_HACK_FAST_TEXTURE_SAMPLING, true);
  Config::SetBaseOrCurrent(Config::GFX_HACK_EFB_EMULATE_FORMAT_CHANGES, emu_fmt);
  Config::SetBaseOrCurrent(Config::GFX_ENHANCE_ARBITRARY_MIPMAP_DETECTION, false);
  ApplyControllerProfile(static_cast<int>(controller_profile));

  LOGI("nativeApplySettings: gfx=%s scale=%dx aspect=%d ws_hack=%d vsync=%d gfx_prof=%d "
       "shader=%d aniso=%d msaa=%ux hires=%d cache_hires=%d cheats=%d cpu_clock=%d%% vbi=%d gpu_tex=%d ctrl=%d stretch=%d vol=%d%% lat=%dms csv=%d",
       g_gfx_backend.c_str(), clamped_scale, static_cast<int>(aspect),
       widescreen_hack ? 1 : 0, vsync ? 1 : 0, clamped_gfx_prof,
       clamped_shader, clamped_aniso, msaa_samples,
       hires_textures ? 1 : 0, cache_hires_textures ? 1 : 0, enable_cheats ? 1 : 0, clamped_clock,
       vbi_skip ? 1 : 0, gpu_tex_decode ? 1 : 0, static_cast<int>(controller_profile),
       audio_stretch ? 1 : 0, clamped_vol, clamped_lat, perf_log_csv ? 1 : 0);
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeSetEmulationSpeed(JNIEnv*, jobject, jfloat speed)
{
  const float clamped = std::clamp(static_cast<float>(speed), 0.25f, 4.0f);
  Config::SetBaseOrCurrent(Config::MAIN_EMULATION_SPEED, clamped);
  LOGI("nativeSetEmulationSpeed: %.2fx", clamped);
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeResetGame(JNIEnv*, jobject)
{
  if (!g_running.load())
    return;
  auto& system = Core::System::GetInstance();
  if (!Core::IsRunning(system))
    return;
  LOGI("nativeResetGame: ResetButton_Tap");
  system.GetProcessorInterface().ResetButton_Tap();
}

JNIEXPORT jdoubleArray JNICALL
Java_com_zerogravity_android_MainActivity_nativeGetLatestMetrics(JNIEnv* env, jobject)
{
  jdouble vals[3] = {
      g_latest_fps.load(std::memory_order_relaxed),
      g_latest_vps.load(std::memory_order_relaxed),
      g_latest_speed_pct.load(std::memory_order_relaxed),
  };
  jdoubleArray arr = env->NewDoubleArray(3);
  if (arr)
    env->SetDoubleArrayRegion(arr, 0, 3, vals);
  return arr;
}

JNIEXPORT jstring JNICALL
Java_com_zerogravity_android_MainActivity_nativeConsumeLastError(JNIEnv* env, jobject)
{
  std::string err;
  {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    if (g_last_error.empty())
      return nullptr;
    err = std::move(g_last_error);
    g_last_error.clear();
  }
  return env->NewStringUTF(err.c_str());
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeRequestStop(JNIEnv*, jobject)
{
  LOGI("nativeRequestStop (non-blocking)");
  g_running.store(false);
  g_buttons.store(0, std::memory_order_relaxed);
  g_stick_x.store(0.0f, std::memory_order_relaxed);
  g_stick_y.store(0.0f, std::memory_order_relaxed);
  g_cstick_x.store(0.0f, std::memory_order_relaxed);
  g_cstick_y.store(0.0f, std::memory_order_relaxed);
  g_l_analog.store(0.0f, std::memory_order_relaxed);
  g_r_analog.store(0.0f, std::memory_order_relaxed);
  g_surface_cv.notify_all();
  g_dispatch_event.Set();
}

JNIEXPORT jintArray JNICALL
Java_com_zerogravity_android_MainActivity_nativeGetEmulationThreadIds(JNIEnv* env, jobject)
{
  const auto tids = CollectEmulationThreadIds();
  jintArray arr = env->NewIntArray(static_cast<jsize>(tids.size()));
  if (arr && !tids.empty())
  {
    env->SetIntArrayRegion(arr, 0, static_cast<jsize>(tids.size()),
                           reinterpret_cast<const jint*>(tids.data()));
  }
  return arr;
}

JNIEXPORT jfloat JNICALL
Java_com_zerogravity_android_MainActivity_nativeGetRumbleStrength(JNIEnv*, jobject)
{
  return g_rumble_strength.load(std::memory_order_relaxed);
}

JNIEXPORT jdouble JNICALL
Java_com_zerogravity_android_MainActivity_nativeGetLatestFps(JNIEnv*, jobject)
{
  return g_latest_fps.load(std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeUpdateDeviceTelemetry(JNIEnv*, jobject,
                                                                      jint batt_temp_deci_c,
                                                                      jint batt_pct,
                                                                      jint thermal_status)
{
  g_batt_temp_deci_c.store(static_cast<int>(batt_temp_deci_c), std::memory_order_relaxed);
  g_batt_pct.store(static_cast<int>(batt_pct), std::memory_order_relaxed);
  g_thermal_status.store(static_cast<int>(thermal_status), std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeStartGame(JNIEnv* env, jobject, jstring j_game_path)
{
  if (g_running.exchange(true))
    return;

  if (g_emu_host_thread.joinable())
    g_emu_host_thread.join();

  const std::string game_path = JStringToStd(env, j_game_path);
  LOGI("nativeStartGame: %s", game_path.c_str());

  g_emu_host_thread = std::thread([game_path]() {
    ANativeWindow* surf = nullptr;
    {
      std::unique_lock<std::mutex> lock(g_surface_mutex);
      g_surface_cv.wait(lock, []() { return g_window != nullptr || !g_running.load(); });
      surf = g_window;
    }
    if (!surf || !g_running.load())
    {
      LOGW("No surface available, aborting start.");
      g_running.store(false);
      return;
    }

    auto boot = BootParameters::GenerateFromFile(game_path);
    if (!boot)
    {
      RecordNativeError("Não foi possível ler a imagem de disco selecionada (arquivo corrompido ou formato incompatível).");
      g_running.store(false);
      return;
    }

    WindowSystemInfo wsi(WindowSystemType::Android, nullptr, surf, surf);
    wsi.render_surface_scale = 1.0f;

    auto& system = Core::System::GetInstance();
    LOGI("Calling BootManager::BootCore (JITARM64 + %s)...", g_gfx_backend.c_str());
    if (!BootManager::BootCore(system, std::move(boot), wsi))
    {
      RecordNativeError("Falha ao inicializar o núcleo com " + g_gfx_backend + ". Tente alternar para OpenGL ES nas Configurações.");
      g_running.store(false);
      return;
    }

    LOGI("BootCore succeeded! Entering host dispatch loop.");
    while (Core::GetState(system) == Core::State::Starting && g_running.load())
      std::this_thread::sleep_for(std::chrono::milliseconds(25));

    g_cpu_tid.store(0, std::memory_order_relaxed);
    Core::RunOnCPUThread(system, []() {
      g_cpu_tid.store(static_cast<int>(syscall(SYS_gettid)), std::memory_order_relaxed);
    });

    // Open diagnostic CSV log only when enabled in Settings
    const std::string diag_path = g_user_dir + "Logs/perf_diag_latest.csv";
    std::FILE* diag_fp = nullptr;
    if (g_perf_log_csv_enabled.load(std::memory_order_relaxed))
    {
      File::CreateFullPath(diag_path);
      diag_fp = std::fopen(diag_path.c_str(), "w");
    }
    if (diag_fp)
    {
      std::time_t now_t = std::time(nullptr);
      char tbuf[64] = {};
      std::strftime(tbuf, sizeof(tbuf), "%Y-%m-%d %H:%M:%S", std::localtime(&now_t));
      std::fprintf(diag_fp,
                   "# session_start=%s gfx=%s scale=%dx aspect=%d widescreen=%d "
                   "cpu_clock=%.0f%% oc_en=%d vbi_skip=%d gpu_tex=%d arb_mip=%d "
                   "ctrl_profile=%d audio_stretch=%d audio_vol=%d "
                   "shader_mode=%d shader_threads=%d audio_lat=%d audio_buf=%d "
                   "efb_access=%d defer_efb=%d skip_efb_ram=%d skip_xfb_ram=%d imm_xfb=%d\n",
                   tbuf, g_gfx_backend.c_str(), Config::Get(Config::GFX_EFB_SCALE),
                   static_cast<int>(Config::Get(Config::GFX_ASPECT_RATIO)),
                   Config::Get(Config::SYSCONF_WIDESCREEN) ? 1 : 0,
                   Config::Get(Config::MAIN_OVERCLOCK) * 100.0f,
                   Config::Get(Config::MAIN_OVERCLOCK_ENABLE) ? 1 : 0,
                   Config::Get(Config::GFX_HACK_VI_SKIP) ? 1 : 0,
                   Config::Get(Config::GFX_ENABLE_GPU_TEXTURE_DECODING) ? 1 : 0,
                   Config::Get(Config::GFX_ENHANCE_ARBITRARY_MIPMAP_DETECTION) ? 1 : 0,
                   g_controller_profile.load(std::memory_order_relaxed),
                   Config::Get(Config::MAIN_AUDIO_PRESERVE_PITCH) ? 1 : 0,
                   Config::Get(Config::MAIN_AUDIO_VOLUME),
                   static_cast<int>(Config::Get(Config::GFX_SHADER_COMPILATION_MODE)),
                   Config::Get(Config::GFX_SHADER_COMPILER_THREADS),
                   Config::Get(Config::MAIN_AUDIO_LATENCY),
                   Config::Get(Config::MAIN_AUDIO_BUFFER_SIZE),
                   Config::Get(Config::GFX_HACK_EFB_ACCESS_ENABLE) ? 1 : 0,
                   Config::Get(Config::GFX_HACK_DEFER_EFB_COPIES) ? 1 : 0,
                   Config::Get(Config::GFX_HACK_SKIP_EFB_COPY_TO_RAM) ? 1 : 0,
                   Config::Get(Config::GFX_HACK_SKIP_XFB_COPY_TO_RAM) ? 1 : 0,
                   Config::Get(Config::GFX_HACK_IMMEDIATE_XFB) ? 1 : 0);
      std::fprintf(diag_fp,
                   "elapsed_s,state,core,fps,vps,speed_pct,max_speed_pct,"
                   "efb_w,efb_h,draw_calls,prims,shader_chg,d_ps,d_vs,ps_total,vs_total,"
                   "d_tex_up,tex_alive,efb_peeks,rss_mb,threads,cpu_pct,"
                   "batt_c,batt_pct,thermal,pc\n");
      std::fflush(diag_fp);
      LOGI("Diagnostic CSV log started: %s", diag_path.c_str());
    }
    else
    {
      LOGW("Could not open diagnostic CSV log: %s", diag_path.c_str());
    }

    const auto session_start = std::chrono::steady_clock::now();
    auto last_sample = session_start;
    double prev_cpu_s = GetProcessCpuSeconds();
    int prev_ps = g_stats.num_pixel_shaders_created;
    int prev_vs = g_stats.num_vertex_shaders_created;
    int prev_tex_up = g_stats.num_textures_uploaded;
    int sample_count = 0;

    while (g_running.load() && Core::IsRunning(system))
    {
      g_dispatch_event.WaitFor(std::chrono::milliseconds(100));
      Core::HostDispatchJobs(system);

      const auto now = std::chrono::steady_clock::now();
      const double dt_s = std::chrono::duration<double>(now - last_sample).count();
      if (dt_s >= 1.0)
      {
        last_sample = now;
        ++sample_count;
        const double elapsed_s = std::chrono::duration<double>(now - session_start).count();
        const int core_state = static_cast<int>(Core::GetState(system));
        const auto& ppc = system.GetPowerPC().GetPPCState();
        const u64 ticks = system.GetCoreTiming().GetTicks();
        const auto* jit_core = system.GetJitInterface().GetCore();
        const char* core_name = jit_core ? jit_core->GetName() : "none";
        const auto& perf = system.GetPerfMetrics();
        const double fps = perf.GetFPS();
        const double vps = perf.GetVPS();
        const double speed_pct = perf.GetSpeed() * 100.0;
        g_latest_fps.store(fps, std::memory_order_relaxed);
        g_latest_vps.store(vps, std::memory_order_relaxed);
        g_latest_speed_pct.store(speed_pct, std::memory_order_relaxed);
        const double max_speed_pct = perf.GetMaxSpeed() * 100.0;
        const u32 efb_w = perf.GetEFBWidth();
        const u32 efb_h = perf.GetEFBHeight();

        const int ps_now = g_stats.num_pixel_shaders_created;
        const int vs_now = g_stats.num_vertex_shaders_created;
        const int tex_up_now = g_stats.num_textures_uploaded;
        const int d_ps = ps_now - prev_ps;
        const int d_vs = vs_now - prev_vs;
        const int d_tex_up = tex_up_now - prev_tex_up;
        prev_ps = ps_now;
        prev_vs = vs_now;
        prev_tex_up = tex_up_now;

        const int draw_calls = g_stats.this_frame.num_draw_calls;
        const int prims = g_stats.this_frame.num_prims;
        const int shader_chg = g_stats.this_frame.num_shader_changes;
        const int tex_alive = g_stats.num_textures_alive;
        const int efb_peeks = g_stats.this_frame.num_efb_peeks;

        int rss_mb = 0;
        int threads = 0;
        ReadProcStatus(rss_mb, threads);
        const double cur_cpu_s = GetProcessCpuSeconds();
        const double cpu_pct = (dt_s > 0.0) ? ((cur_cpu_s - prev_cpu_s) / dt_s) * 100.0 : 0.0;
        prev_cpu_s = cur_cpu_s;

        const double batt_c = g_batt_temp_deci_c.load(std::memory_order_relaxed) / 10.0;
        const int batt_pct = g_batt_pct.load(std::memory_order_relaxed);
        const int thermal = g_thermal_status.load(std::memory_order_relaxed);

        if (diag_fp)
        {
          std::fprintf(diag_fp,
                       "%.1f,%d,%s,%.1f,%.1f,%.0f,%.0f,%u,%u,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.0f,%.1f,%d,%d,0x%08X\n",
                       elapsed_s, core_state, core_name, fps, vps, speed_pct, max_speed_pct,
                       efb_w, efb_h, draw_calls, prims, shader_chg, d_ps, d_vs, ps_now, vs_now,
                       d_tex_up, tex_alive, efb_peeks, rss_mb, threads, cpu_pct,
                       batt_c, batt_pct, thermal, ppc.pc);
          if ((sample_count % 5) == 0)
            std::fflush(diag_fp);
        }

        if ((sample_count % 2) == 0)
        {
          LOGI("[perf] core=%s fps=%.1f vps=%.1f speed=%.0f%% max=%.0f%% d_ps=%d d_vs=%d rss=%dMB cpu=%.0f%% batt=%.1fC pc=0x%08X ticks=%llu",
               core_name, fps, vps, speed_pct, max_speed_pct, d_ps, d_vs, rss_mb, cpu_pct, batt_c,
               ppc.pc, static_cast<unsigned long long>(ticks));
        }
      }
    }

    if (diag_fp)
    {
      std::fflush(diag_fp);
      std::fclose(diag_fp);
      LOGI("Diagnostic CSV log closed (%d samples): %s", sample_count, diag_path.c_str());
    }

    LOGI("Stopping core...");
    Core::Stop(system);
    while (Core::GetState(system) != Core::State::Uninitialized)
    {
      Core::HostDispatchJobs(system);
      std::this_thread::sleep_for(std::chrono::milliseconds(25));
    }
    Core::Shutdown(system);
    LOGI("Core stopped cleanly.");
    g_running.store(false);
  });
}

JNIEXPORT void JNICALL
Java_com_zerogravity_android_MainActivity_nativeStopGame(JNIEnv*, jobject)
{
  LOGI("nativeStopGame");
  g_running.store(false);
  g_buttons.store(0, std::memory_order_relaxed);
  g_stick_x.store(0.0f, std::memory_order_relaxed);
  g_stick_y.store(0.0f, std::memory_order_relaxed);
  g_cstick_x.store(0.0f, std::memory_order_relaxed);
  g_cstick_y.store(0.0f, std::memory_order_relaxed);
  g_l_analog.store(0.0f, std::memory_order_relaxed);
  g_r_analog.store(0.0f, std::memory_order_relaxed);
  g_surface_cv.notify_all();
  g_dispatch_event.Set();
  if (g_emu_host_thread.joinable())
    g_emu_host_thread.join();
}

}  // extern "C"
