"""Create an isolated Tattempo source-development module for one Uni host and Apple SDK."""
import argparse
import json
import os
from pathlib import Path
import plistlib
import shutil
import subprocess
import tempfile
import zipfile

UNI = Path(__file__).resolve().parent
ROOT = UNI.parent
PACKAGE = "Sandrox-Tattempo"
FRAMEWORK = "TattempoBridge"


def android(destination, core, classic):
    destination.mkdir(parents=True)
    shutil.copyfile(core, destination / "tattempo.aar")
    inputs = [core]
    sources = sorted((ROOT / "bridge/android").rglob("*.java"))
    if classic:
        inputs.append(classic / "android/SDK/libs/uniapp-v8-release.aar")
        sources.append(UNI / "legacy/TattempoModule.java")
    with tempfile.TemporaryDirectory(dir=destination) as temp:
        work = Path(temp)
        jars = [Path(os.environ["ANDROID_HOME"]) / "platforms/android-36/android.jar"]
        for aar in inputs:
            with zipfile.ZipFile(aar) as archive:
                output = work / (aar.stem + ".jar")
                output.write_bytes(archive.read("classes.jar"))
                jars.append(output)
        classes = work / "classes"
        classes.mkdir()
        subprocess.run(["javac", "--release", "11", "-encoding", "UTF-8", "-classpath",
                        os.pathsep.join(map(str, jars)), "-d", classes, *sources], check=True)
        with zipfile.ZipFile(work / "classes.jar", "w", zipfile.ZIP_DEFLATED) as jar:
            for cls in sorted(classes.rglob("*.class")):
                jar.write(cls, cls.relative_to(classes))
        with zipfile.ZipFile(destination / "tattempo-bridge.aar", "w", zipfile.ZIP_DEFLATED) as out:
            out.write(work / "classes.jar", "classes.jar")
            out.writestr("AndroidManifest.xml", '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.sandrox.tattempo.bridge"><uses-sdk android:minSdkVersion="26"/></manifest>')
            if classic:
                out.writestr("proguard.txt", "-keep class com.sandrox.tattempo.uni.TattempoModule { public *; }\n")


def ios(destination, sdk, arch, classic, version):
    simulator = sdk == "iphonesimulator"
    target = arch + "-apple-ios15.0" + ("-simulator" if simulator else "")
    path = subprocess.check_output(["xcrun", "--sdk", sdk, "--show-sdk-path"], text=True).strip()
    bundle = destination / (FRAMEWORK + ".framework")
    (bundle / "Headers").mkdir(parents=True)
    (bundle / "Modules").mkdir()
    shutil.copyfile(UNI / "TattempoBridge.h", bundle / "Headers/TattempoBridge.h")
    (bundle / "Modules/module.modulemap").write_text(
        'framework module TattempoBridge { umbrella header "TattempoBridge.h" export * }\n')
    swift = ["xcrun", "--sdk", sdk, "swiftc", "-j", "2", "-sdk", path, "-target", target, "-emit-library",
             "-module-name", FRAMEWORK, "-Xlinker", "-install_name", "-Xlinker",
             "@rpath/TattempoBridge.framework/TattempoBridge", "-o", bundle / FRAMEWORK,
             *sorted((ROOT / "Sources/Tattempo").glob("*.swift")), *sorted((ROOT / "bridge/ios").glob("*.swift"))]
    with tempfile.TemporaryDirectory(dir=destination) as temp:
        if classic:
            inc = classic / "ios/SDK/inc"
            obj = Path(temp) / "TattempoModule.o"
            subprocess.run(["xcrun", "--sdk", sdk, "clang", "-target", target, "-isysroot", path,
                            *["-I" + str(d) for d in [inc, *sorted(inc.iterdir())] if d.is_dir()],
                            "-fobjc-arc", "-F", destination, "-c", UNI / "legacy/TattempoModule.m", "-o", obj],
                           check=True)
            swift.extend([obj, "-F", classic / "ios/SDK/Libs", "-framework", "DCUniBase"])
        subprocess.run(swift, check=True)
    (bundle / "Info.plist").write_bytes(plistlib.dumps(dict(
        CFBundleExecutable=FRAMEWORK, CFBundleName=FRAMEWORK,
        CFBundleIdentifier="io.github.sandroxy.tattempo.bridge", CFBundleInfoDictionaryVersion="6.0",
        CFBundlePackageType="FMWK", CFBundleVersion="1", CFBundleShortVersionString=version.split("-")[0],
        MinimumOSVersion="15.0", CFBundleSupportedPlatforms=["iPhoneSimulator" if simulator else "iPhoneOS"])))


def prepare(args):
    out = args.output
    if out.name != PACKAGE or out.exists():
        raise ValueError("Use a new module directory named " + PACKAGE)
    version = json.loads((ROOT / "plugin.json").read_text())["version"]
    package = dict(id=PACKAGE, name=PACKAGE, displayName="Tattempo", version=version,
                   description="Native haptic patterns and live playback")
    classic = args.classic if args.mode == "legacy" else None
    if args.mode == "legacy":
        if not classic:
            raise ValueError("Supply the classic SDK for legacy")

        def plugin(name):
            return dict(type="module", name=PACKAGE, **{"class": name})

        package.update(_dp_type="nativeplugin", _dp_nativeplugin={
            "android": dict(integrateType="aar", minSdkVersion=26, dependencies=[],
                            plugins=[plugin("com.sandrox.tattempo.uni.TattempoModule")]),
            "ios": dict(integrateType="framework", deploymentTarget="15.0", plugins=[plugin("TattempoModule")],
                        frameworks=["TattempoBridge.framework"], embedFrameworks=["TattempoBridge.framework"])})
        libs, frameworks = out / "android", out / "ios"
    else:
        package.update(dcloudext={"type": "uts"}, uni_modules={"dependencies": []})
        shutil.copytree(UNI / "uts/utssdk", out / "utssdk")
        libs, frameworks = out / "utssdk/app-android/libs", out / "utssdk/app-ios/Frameworks"
    arch = "arm64" if args.mode == "x" or args.ios_sdk == "iphoneos" else "x86_64"
    android(libs, args.aar, classic)
    ios(frameworks, args.ios_sdk, arch, classic, version)
    shutil.copytree(ROOT / "bridge/js", out / "js_sdk")
    source = "const native = uni.requireNativePlugin('Sandrox-Tattempo')" if classic else (
        "import * as native from '@/uni_modules/Sandrox-Tattempo'")
    entry = (UNI / "index.js").read_text().replace("// @native-module", source)
    (out / "js_sdk/index.js").write_text(entry)
    shutil.copyfile(UNI / "index.d.ts", out / "js_sdk/index.d.ts")
    (out / "package.json").write_text(json.dumps(package, indent=2) + "\n")
    (out / "development.json").write_text(json.dumps(dict(kind="plugin-source-development",
        acceptanceEligible=False, mode=args.mode, iosSDK=args.ios_sdk, iosArchitecture=arch)) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", choices=("legacy", "uts", "x"), required=True)
    parser.add_argument("--ios-sdk", choices=("iphoneos", "iphonesimulator"), required=True)
    parser.add_argument("--classic", type=Path)
    parser.add_argument("--aar", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    prepare(parser.parse_args())
