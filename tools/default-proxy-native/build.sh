#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
lib="$root/AndroidLibXrayLite"
# The checked-out gitlink defines all dependency revisions. Work on copies so upstream sources stay clean.
work="$(mktemp -d "${RUNNER_TEMP:?Run via GitHub Actions}/v3ray-dashboard.XXXXXX")"
export PATH="$(go env GOPATH)/bin:$PATH"
export ANDROID_NDK_HOME="${ANDROID_HOME:?}/ndk/29.0.14206865"
# Keep the two matching binding tools ahead of any preinstalled versions.
export GOBIN="$(go env GOPATH)/bin"
mkdir -p "$work/lib" "$root/V2rayNG/app/libs"
git -C "$lib" archive HEAD | tar -x -C "$work/lib"
cd "$work/lib"
xray_version="$(go list -m -f '{{.Version}}' github.com/xtls/xray-core)"
mobile_version="$(go list -m -f '{{.Version}}' golang.org/x/mobile)"
go mod download "github.com/xtls/xray-core@$xray_version"
xray_cache="$(go list -m -f '{{.Dir}}' github.com/xtls/xray-core)"
cp -R "$xray_cache" "$work/xray"
chmod -R u+w "$work/xray"
go mod edit -replace "github.com/xtls/xray-core=$work/xray"
python3 "$root/tools/default-proxy-native/apply.py" "$work/lib" "$work/xray"
gofmt -w libv2ray_main.go "$work/xray/app/proxyman/outbound/handler.go" "$work/xray/app/dispatcher/default.go" "$work/xray/app/dispatcher/"dashboard_telemetry*.go "$work/xray/app/router/strategy_priority.go" "$work/xray/app/router/strategy_priority_test.go"
go test -mod=mod github.com/xtls/xray-core/app/dispatcher -run '^TestDashboard'
go test -mod=mod github.com/xtls/xray-core/app/router -run '^TestPriority'
go install "golang.org/x/mobile/cmd/gomobile@$mobile_version"
go install "golang.org/x/mobile/cmd/gobind@$mobile_version"
mkdir -p assets data
bash gen_assets.sh download
cp -v data/*.dat assets/
gomobile bind -v -target=android/arm,android/arm64,android/386,android/amd64 -androidapi 24 -trimpath -ldflags='-s -w -buildid= -checklinkname=0' -o "$work/libv2ray.aar" ./
cp "$work/libv2ray.aar" "$root/V2rayNG/app/libs/libv2ray.aar"
python3 - "$root/V2rayNG/app/libs/libv2ray.aar" <<'PY'
import sys
from zipfile import ZipFile
with ZipFile(sys.argv[1]) as aar:
    for abi in ('armeabi-v7a', 'arm64-v8a', 'x86', 'x86_64'):
        assert f'jni/{abi}/libgojni.so' in aar.namelist(), abi
PY
