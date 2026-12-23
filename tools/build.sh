#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
T="$PWD/tools"
mkdir -p "$T/api-intermediary" "$T/api-named" build/classes build/libs
unzip -nq "$T/fabric-api.jar" 'META-INF/jars/*' -d "$T/api-intermediary"
for f in "$T"/api-intermediary/META-INF/jars/fabric-{rendering-v1,object-builder-api-v1,item-group-api-v1,api-base,resource-loader-v0,events-interaction-v0,networking-api-v1,lifecycle-events-v1,message-api-v1,entity-events-v1}-*.jar; do
 [[ -s "$T/api-named/${f##*/}" ]] || java -XX:ActiveProcessorCount=2 -jar "$T/tiny-remapper.jar" "$f" "$T/api-named/${f##*/}" "$T/yarn.tiny" intermediary named
done
libs=$(find "$T/libs" "$T/api-named" -name '*.jar' -printf ':%p')
mixin="$T/sponge-mixin.jar"
[[ -s "$mixin" ]] || { echo "Run bash tools/fetch.sh first"; exit 1; }
cp="$T/mc-named.jar:$T/fabric-loader.jar$libs:$mixin"
java -jar "$T/ecj.jar" -21 -proc:none -encoding UTF-8 -cp "$cp" -d build/classes $(find src/main/java -name '*.java')
python - <<'PY'
from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
with ZipFile('build/libs/flint-named.jar','w',ZIP_DEFLATED) as z:
 for root in map(Path,['build/classes','src/main/resources']):
  for p in sorted(root.rglob('*')):
   if p.is_file(): z.write(p,p.relative_to(root))
PY
out=build/libs/flint-companion-0.1.0-alpha.67.jar
rm -f "$out"
java -XX:ActiveProcessorCount=3 -Xmx1g -jar "$T/tiny-remapper.jar" build/libs/flint-named.jar "$out" "$T/yarn.tiny" named intermediary "$T/mc-named.jar" "$T"/api-named/*.jar
