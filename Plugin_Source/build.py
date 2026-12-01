#!/usr/bin/env python3
from pathlib import Path
import argparse,hashlib,json,subprocess,shutil,zipfile,os
ap=argparse.ArgumentParser();ap.add_argument('--fiji',required=True);a=ap.parse_args();root=Path(__file__).resolve().parent;package=root.parent;fiji=Path(a.fiji);javac=next((fiji/'java').rglob('javac'));cp=os.pathsep.join(str(j)for folder in ['jars','plugins']for j in(fiji/folder).rglob('*.jar'));build=root/'build';build.mkdir(exist_ok=True);classes=build/'classes';classes.mkdir(exist_ok=True);src=root/'src/main/java/org/sl3d/NucRec3D_Plugin.java';subprocess.run([str(javac),'--release','8','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),str(src)],check=True)
export=build/'export';export.mkdir(exist_ok=True);es=build/'ExportBridge.java';es.write_text(src.read_text().replace('package org.sl3d;','package org.nucrec3d.v263;').replace('NucRec3D_Plugin','ExportBridge'));subprocess.run([str(javac),'--release','8','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(export),str(es)],check=True)
with zipfile.ZipFile(build/'nucrec3d-export.jar','w',zipfile.ZIP_DEFLATED)as z:
 for p in export.rglob('*.class'):z.write(p,p.relative_to(export))
for platform in ['MacPython','Windows']:
 folder=package/platform;shutil.copy2(build/'nucrec3d-export.jar',folder/'support/nucrec3d-export.jar');hashes={str(p.relative_to(folder)):hashlib.sha256(p.read_bytes()).hexdigest()for p in folder.rglob('*')if p.is_file()and p.name!='FILE_SHA256.json'};(folder/'FILE_SHA256.json').write_text(json.dumps(hashes,indent=2));dest=classes/'engines'/platform;shutil.copytree(folder,dest,dirs_exist_ok=True);hashes={str(p.relative_to(dest)):hashlib.sha256(p.read_bytes()).hexdigest()for p in dest.rglob('*')if p.is_file()and p.name!='resources.properties'};(dest/'resources.properties').write_text(''.join(name.encode('unicode_escape').decode('ascii')+'='+h+'\n'for name,h in hashes.items()),encoding='ascii')
shutil.copy2(root/'src/main/resources/plugins.config',classes/'plugins.config');dist=package/'Plugin';dist.mkdir(exist_ok=True)
with zipfile.ZipFile(dist/'NucRec3D_Fiji_Plugin-2.6.3.jar','w',zipfile.ZIP_DEFLATED)as z:
 for p in classes.rglob('*'):
  if p.is_file():z.write(p,p.relative_to(classes))
print(dist/'NucRec3D_Fiji_Plugin-2.6.3.jar')
