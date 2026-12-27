#include <chrono>
#include <cstdio>
#include <memory>
#include <string>
#include <thread>
#include <vector>

#include "AudioCommon/AudioCommon.h"
#include "Common/FileUtil.h"
#include "Common/WindowSystemInfo.h"
#include "Core/Boot/Boot.h"
#include "Core/Boot/BootManager.h"
#include "Core/Config/MainSettings.h"
#include "Core/Core.h"
#include "Core/CoreTiming.h"
#include "Core/DolphinAnalytics.h"
#include "Core/HW/GCPad.h"
#include "Core/Host.h"
#include "Core/PowerPC/PowerPC.h"
#include "Core/System.h"
#include "InputCommon/ControllerInterface/ControllerInterface.h"
#include "UICommon/UICommon.h"

std::vector<std::string> Host_GetPreferredLocales() { return {}; }
void Host_PPCSymbolsChanged() {}
void Host_PPCBreakpointsChanged() {}
bool Host_UIBlocksControllerState() { return false; }
void Host_Message(const HostMessageID) {}
void Host_UpdateTitle(const std::string& title) {
  std::printf("[host] title: %s\n", title.c_str());
  std::fflush(stdout);
}
void Host_UpdateDisasmDialog() {}
void Host_JitCacheInvalidation() {}
void Host_JitProfileDataWiped() {}
void Host_RequestRenderWindowSize(int, int) {}
void Host_RefreshDSPDebuggerWindow() {}
bool Host_RendererHasFocus() { return true; }
bool Host_RendererIsFullscreen() { return false; }
bool Host_RendererHasFullFocus() { return true; }
void Host_YieldToUI() {}
void Host_TitleChanged() {}
void Host_UpdateDiscordClientID(const std::string&) {}
bool Host_UpdateDiscordPresenceRaw(const std::string&, const std::string&, const std::string&,
                                   const std::string&, const std::string&, const std::string&,
                                   int64_t, int64_t, int, int) { return false; }
bool Host_TASInputHasFocus() { return false; }
std::unique_ptr<GBAHostInterface> Host_CreateGBAHost(std::weak_ptr<HW::GBA::Core>) {
  return nullptr;
}
void Host_UpdateProgressDialog(const char*, int, int) {}
void Host_Error(const std::string&) {}

int main(int argc, char** argv)
{
  const std::string user_dir = "/data/local/tmp/zg_user/";
  const std::string boot_path = (argc > 1) ? argv[1] : "/data/local/tmp/game/main.dol";
  const int cpu_core = (argc > 2) ? std::atoi(argv[2]) : static_cast<int>(PowerPC::CPUCore::JITARM64);
  const int run_seconds = (argc > 3) ? std::atoi(argv[3]) : 3;

  std::printf("[poc] user_dir=%s\n", user_dir.c_str());
  std::printf("[poc] boot_path=%s\n", boot_path.c_str());
  std::printf("[poc] cpu_core=%d (4=JITARM64, 0=Interpreter, 5=CachedInterp, 6=StaticRecomp)\n", cpu_core);
  std::fflush(stdout);

  File::SetSysDirectory("/data/local/tmp/zg_sys/");
  DolphinAnalytics::AndroidSetGetValFunc([](std::string) { return std::string(); });
  UICommon::SetUserDirectory(user_dir);
  UICommon::CreateDirectories();
  UICommon::Init();

  Config::SetBaseOrCurrent(Config::MAIN_CPU_CORE, static_cast<PowerPC::CPUCore>(cpu_core));
  Config::SetBaseOrCurrent(Config::MAIN_GFX_BACKEND, std::string("Null"));
  Config::SetBaseOrCurrent(Config::MAIN_AUDIO_BACKEND, std::string(BACKEND_NULLSOUND));
  Config::SetBaseOrCurrent(Config::MAIN_DSP_HLE, true);
  Config::SetBaseOrCurrent(Config::MAIN_CPU_THREAD, false);
  Config::SetBaseOrCurrent(Config::MAIN_FAST_DISC_SPEED, true);
  Config::SetBaseOrCurrent(Config::MAIN_SYNC_GPU, false);

  std::printf("[poc] UICommon initialized. Generating boot params...\n");
  std::fflush(stdout);

  auto boot = BootParameters::GenerateFromFile(boot_path);
  if (!boot)
  {
    std::fprintf(stderr, "[poc] ERROR: BootParameters::GenerateFromFile failed for %s\n", boot_path.c_str());
    UICommon::Shutdown();
    return 1;
  }

  WindowSystemInfo wsi;
  wsi.type = WindowSystemType::Headless;
  g_controller_interface.Initialize(wsi);
  Pad::Initialize();

  auto& system = Core::System::GetInstance();
  std::printf("[poc] Calling BootManager::BootCore...\n");
  std::fflush(stdout);

  if (!BootManager::BootCore(system, std::move(boot), wsi))
  {
    std::fprintf(stderr, "[poc] ERROR: BootManager::BootCore failed\n");
    UICommon::Shutdown();
    return 2;
  }

  std::printf("[poc] BootCore returned TRUE! Running for %ds...\n", run_seconds);
  std::fflush(stdout);

  for (int i = 0; i < run_seconds * 4; ++i)
  {
    std::this_thread::sleep_for(std::chrono::milliseconds(250));
    const auto state = Core::GetState(system);
    const u32 pc = system.GetPowerPC().GetPPCState().pc;
    const u32 lr = system.GetPowerPC().GetPPCState().spr[8];
    const u64 ticks = system.GetCoreTiming().GetTicks();
    std::printf("[poc] t=%.2fs state=%d pc=0x%08X lr=0x%08X ticks=%llu\n",
                (i + 1) * 0.25, static_cast<int>(state), pc, lr,
                static_cast<unsigned long long>(ticks));
    std::fflush(stdout);
    if (state == Core::State::Uninitialized)
      break;
  }

  std::printf("[poc] Stopping core...\n");
  std::fflush(stdout);
  Core::Stop(system);
  while (Core::GetState(system) != Core::State::Uninitialized)
    std::this_thread::sleep_for(std::chrono::milliseconds(50));

  UICommon::Shutdown();
  std::printf("[poc] Clean shutdown!\n");
  return 0;
}
