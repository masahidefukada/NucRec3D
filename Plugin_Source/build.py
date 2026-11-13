#!/usr/bin/env python3
"""Build against an installed Fiji; Python is a developer build tool only."""
import argparse, hashlib, json, os, pathlib, shutil, subprocess, zipfile
p=argparse.ArgumentParser();p.add_argument('--fiji',required=True);p.add_argument('--jdk',help='JDK bin directory (otherwise Fiji bundled JDK)');a=p.parse_args()
root=pathlib.Path(__file__).resolve().parent; project=root.parents[1]; fiji=pathlib.Path(a.fiji)
jdk=pathlib.Path(a.jdk) if a.jdk else next(x.parent for x in (fiji/'java').rglob('javac'))
cp=os.pathsep.join(str(x) for folder in ('jars','plugins') for x in (fiji/folder).rglob('*.jar'))
build=root/'build';classes=build/'classes';shutil.rmtree(build,ignore_errors=True);classes.mkdir(parents=True)
resources=root/'src/main/resources';shutil.copytree(resources,classes,dirs_exist_ok=True)
engine=root.parent
if not engine.is_dir():engine=project/'SL3D_Releases/v2/SL3D_v2_6_1'
manifest={}
for platform in ('Windows','MacPython'):
 src=engine/platform;dest=classes/'engines'/platform;shutil.copytree(src,dest)
 records={str(x.relative_to(dest)):hashlib.sha256(x.read_bytes()).hexdigest() for x in dest.rglob('*') if x.is_file()}
 (dest/'resources.properties').write_text(''.join(name.encode('unicode_escape').decode('ascii')+'='+sha+'\n' for name,sha in records.items()),encoding='ascii')
 manifest[platform]=records
subprocess.run([str(jdk/'javac'),'--release','8','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*[str(x) for x in (root/'src/main/java').rglob('*.java')]],check=True)
dist=root/'dist';dist.mkdir(exist_ok=True);jar=dist/'NucRec3D_-2.6.1.jar'
with zipfile.ZipFile(jar,'w',compression=zipfile.ZIP_DEFLATED) as z:
 for file in sorted(classes.rglob('*')):
  if file.is_file():z.write(file,str(file.relative_to(classes)))
(root/'ENGINE_BUNDLE_SHA256.json').write_text(json.dumps(manifest,indent=2,ensure_ascii=False)+'\n')
(dist/'SHA256SUMS.txt').write_text(hashlib.sha256(jar.read_bytes()).hexdigest()+'  '+jar.name+'\n')
(build/'environment.json').write_text(json.dumps({'fiji':str(fiji),'java':str(jdk/'java'),'javac':str(jdk/'javac'),'classpath':cp},indent=2)+'\n')
print(jar)
