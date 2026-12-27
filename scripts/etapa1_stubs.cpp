#include <memory>
#include "DolphinNoGUI/Platform.h"
#include "InputCommon/ControllerInterface/Android/Android.h"
#include "InputCommon/ControllerInterface/InputBackend.h"

namespace ciface::Core { class Device; }
struct _JNIEnv;
struct _jobject;
using jobject = _jobject*;
using JNIEnv = _JNIEnv;

std::unique_ptr<Platform> Platform::CreateFBDevPlatform() {
  return nullptr;
}

jobject CoreDeviceToJava(JNIEnv*, std::shared_ptr<ciface::Core::Device>) {
  return nullptr;
}

namespace ciface::Android
{
class DummyInputBackend final : public ciface::InputBackend
{
public:
  explicit DummyInputBackend(ControllerInterface* ci) : ciface::InputBackend(ci) {}
  void PopulateDevices() override {}
};

std::unique_ptr<ciface::InputBackend> CreateInputBackend(ControllerInterface* ci)
{
  return std::make_unique<DummyInputBackend>(ci);
}
}  // namespace ciface::Android
