#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
pids=()
download() { [[ -s "$2" ]] || { curl -fLsS --retry 2 --max-time 90 "$1" -o "$2.tmp" && mv "$2.tmp" "$2"; }; }
F=https://maven.fabricmc.net/net/fabricmc
download https://piston-meta.mojang.com/mc/game/version_manifest_v2.json versions.json
url=$(python -c 'import json;print(next(x["url"] for x in json.load(open("versions.json"))["versions"] if x["id"]=="1.21.1"))')
download "$url" version.json
(
for k in client server; do
 read -r url hash < <(python -c 'import json,sys; d=json.load(open("version.json"))["downloads"][sys.argv[1]];print(d["url"],d["sha1"])' "$k")
 download "$url" "mc-$k.jar"
 echo "$hash  mc-$k.jar" | sha1sum -c -
done
) & pids+=("$!")
download "$F/intermediary/1.21.1/intermediary-1.21.1-v2.jar" intermediary.jar & pids+=("$!")
download "$F/yarn/1.21.1+build.3/yarn-1.21.1+build.3-v2.jar" yarn.jar & pids+=("$!")
download "$F/tiny-remapper/0.10.4/tiny-remapper-0.10.4-fat.jar" tiny-remapper.jar & pids+=("$!")
download "$F/fabric-loader/0.16.14/fabric-loader-0.16.14.jar" fabric-loader.jar & pids+=("$!")
download "$F/sponge-mixin/0.15.5+mixin.0.8.7/sponge-mixin-0.15.5+mixin.0.8.7.jar" sponge-mixin.jar & pids+=("$!")
download "$F/fabric-api/fabric-api/0.116.7+1.21.1/fabric-api-0.116.7+1.21.1.jar" fabric-api.jar & pids+=("$!")
download https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.40.0/ecj-3.40.0.jar ecj.jar & pids+=("$!")
failed=0
for pid in "${pids[@]}"; do wait "$pid" || failed=1; done
(( failed == 0 )) || exit 1
for f in intermediary yarn tiny-remapper fabric-loader sponge-mixin ecj mc-client mc-server fabric-api; do unzip -tq "$f.jar"; done
unzip -p intermediary.jar mappings/mappings.tiny > intermediary.tiny
unzip -p yarn.jar mappings/mappings.tiny > yarn.tiny
mkdir -p libs
unzip -nq mc-server.jar 'META-INF/libraries/*' -d libs
[[ -s mc-intermediary.jar ]] || java -XX:ActiveProcessorCount=3 -Xmx1g -jar tiny-remapper.jar mc-client.jar mc-intermediary.jar intermediary.tiny official intermediary
[[ -s mc-named.jar ]] || java -XX:ActiveProcessorCount=3 -Xmx1g -jar tiny-remapper.jar mc-intermediary.jar mc-named.jar yarn.tiny intermediary named
