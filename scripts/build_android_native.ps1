param(
  [string]$NdkVersion = "27.0.12077973"
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $PSScriptRoot
$Ndk = "$env:LOCALAPPDATA\Android\Sdk\ndk\$NdkVersion"
$Cxx = "$Ndk\toolchains\llvm\prebuilt\windows-x86_64\bin\clang++.exe"
$Strip = "$Ndk\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-strip.exe"

$Dolphin = "$Root\SR-Source\external\ModernGekko\vendor\dolphin"
$BuildDir = "$Root\SR-Source\build\dolphin-android-test"
$ObjDir = "$Root\SR-Source\build\etapa2-native"
$JniLibs = "$Root\android\app\src\main\jniLibs\arm64-v8a"
$AssetsSys = "$Root\android\app\src\main\assets\Sys"

New-Item -ItemType Directory -Force -Path $ObjDir, $JniLibs | Out-Null

$Incs = @(
  "-I$Dolphin\Source\Core",
  "-I$Dolphin\Source\Android",
  "-I$Dolphin\GXRuntime\include",
  "-I$Dolphin\Externals\fmt\fmt\include",
  "-I$BuildDir\Source\Core\Common"
)
$Defs = @("-DANDROID", "-D_M_ARM_64=1", "-D_ARCH_64=1", "-DFMT_HEADER_ONLY=0")
$Flags = @("--target=aarch64-linux-android30", "-std=c++2b", "-O2", "-fPIC", "-fno-exceptions")

Write-Host "[build] Compiling native_bridge.cpp..."
& $Cxx @Flags @Defs @Incs -c "$Root\android\app\src\main\cpp\native_bridge.cpp" -o "$ObjDir\native_bridge.o"
if ($LASTEXITCODE -ne 0) { throw "native_bridge.cpp compile failed" }

Write-Host "[build] Compiling etapa1_stubs.cpp (fPIC)..."
& $Cxx @Flags @Defs @Incs -c "$Root\scripts\etapa1_stubs.cpp" -o "$ObjDir\etapa1_stubs.o"
if ($LASTEXITCODE -ne 0) { throw "etapa1_stubs.cpp compile failed" }

$Cc = "$Ndk\toolchains\llvm\prebuilt\windows-x86_64\bin\clang.exe"
Write-Host "[build] Compiling cpu_exception.c (fPIC)..."
& $Cc --target=aarch64-linux-android30 -std=c11 -O2 -fPIC "-I$Dolphin\GXRuntime\include" -c "$Dolphin\GXRuntime\src\core\cpu_exception.c" -o "$ObjDir\cpu_exception.o"
if ($LASTEXITCODE -ne 0) { throw "cpu_exception.c compile failed" }

$Objs = @("$ObjDir\native_bridge.o", "$ObjDir\etapa1_stubs.o", "$ObjDir\cpu_exception.o")
$Libs = @(
  "$BuildDir\Source\Core\UICommon\libuicommon.a",
  "$BuildDir\Source\Core\Core\libcore.a",
  "$BuildDir\Source\Core\DiscIO\libdiscio.a",
  "$BuildDir\Source\Core\VideoBackends\Null\libvideonull.a",
  "$BuildDir\Source\Core\VideoBackends\OGL\libvideoogl.a",
  "$BuildDir\Source\Core\VideoBackends\Software\libvideosoftware.a",
  "$BuildDir\Source\Core\VideoBackends\Vulkan\libvideovulkan.a",
  "$BuildDir\Source\Core\VideoCommon\libvideocommon.a",
  "$BuildDir\Source\Core\Core\libcore.a",
  "$BuildDir\Source\Core\InputCommon\libinputcommon.a",
  "$BuildDir\Source\Core\AudioCommon\libaudiocommon.a",
  "$BuildDir\Externals\FreeSurround\libFreeSurround.a",
  "$BuildDir\Externals\LZO\liblzo2.a",
  "$BuildDir\Externals\lz4\lz4\build\cmake\liblz4.a",
  "$BuildDir\Externals\cubeb\libcubeb.a",
  "$BuildDir\Externals\bzip2\libbzip2.a",
  "$BuildDir\Source\Android\jni\AndroidCommon\libandroidcommon.a",
  "$BuildDir\Source\Core\Common\libcommon.a",
  "$BuildDir\Externals\enet\enet\libenet.a",
  "$BuildDir\Externals\SFML\libsfml-network.a",
  "$BuildDir\Externals\SFML\libsfml-system.a",
  "$BuildDir\Externals\curl\curl\lib\libcurl.a",
  "$BuildDir\Externals\mbedtls\library\libmbedtls.a",
  "$BuildDir\Externals\mbedtls\library\libmbedx509.a",
  "$BuildDir\Externals\mbedtls\library\libmbedcrypto.a",
  "$BuildDir\Externals\FatFs\libFatFs.a",
  "$BuildDir\Externals\libadrenotools\libadrenotools.a",
  "$BuildDir\Externals\libadrenotools\lib\linkernsbypass\liblinkernsbypass.a",
  "$BuildDir\Externals\libspng\libspng\libspng_static.a",
  "$BuildDir\Externals\xxhash\libxxhash.a",
  "$BuildDir\Externals\implot\libimplot.a",
  "$BuildDir\Externals\imgui\libimgui.a",
  "$BuildDir\Externals\glslang\glslang\SPIRV\libSPIRV.a",
  "$BuildDir\Externals\glslang\glslang\glslang\libglslang.a",
  "$BuildDir\Externals\tinygltf\libtinygltf.a",
  "$BuildDir\Externals\fmt\fmt\libfmt.a",
  "$BuildDir\Externals\minizip-ng\minizip-ng\libminizip-ng.a",
  "$BuildDir\Externals\zlib-ng\zlib-ng\libz.a",
  "$BuildDir\Externals\liblzma\liblzma.a",
  "$BuildDir\Externals\zstd\zstd\build\cmake\lib\libzstd.a",
  "$BuildDir\Externals\pugixml\pugixml\libpugixml.a",
  "$BuildDir\Externals\cpp-optparse\libcpp-optparse.a"
)

$OutSo = "$JniLibs\libzgandroid.so"
Write-Host "[build] Linking $OutSo..."
& $Cxx --target=aarch64-linux-android30 -shared -static-libstdc++ "-Wl,--allow-multiple-definition" "-Wl,-z,max-page-size=16384" @Objs @Libs -landroid -llog -lOpenSLES -lEGL -ldl -latomic -lm -o $OutSo
if ($LASTEXITCODE -ne 0) { throw "Link failed" }

Write-Host "[build] Stripping $OutSo..."
& $Strip $OutSo
Get-Item $OutSo | Select-Object Name,Length

Write-Host "[build] Copying Dolphin Data/Sys assets (without Themes/)..."
if (Test-Path $AssetsSys) { Remove-Item -Recurse -Force $AssetsSys }
Copy-Item -Recurse "$Dolphin\Data\Sys" $AssetsSys
if (Test-Path "$AssetsSys\Themes") { Remove-Item -Recurse -Force "$AssetsSys\Themes" }
Write-Host "[build] Done!"
