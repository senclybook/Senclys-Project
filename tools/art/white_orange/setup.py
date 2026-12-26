from pathlib import Path
import os,sys,shutil,subprocess,tempfile,zipfile
HERE=Path(__file__).resolve().parent
ROOT=next((p for p in HERE.parents if (p/'tools/qa/harness.py').is_file() and (p/'src/main/java/plan/sencly').is_dir()),None)
if ROOT is None: raise SystemExit("本目录应位于天书工程源码仓库内")
sys.path[:0]=[str(ROOT/"tools/qa"),str(ROOT/"tools")]
import harness as h
b=h.b
CACHE=ROOT/'.build/white-orange'
stage=CACHE/'base'
mods=stage/"mods"
def setup():
    profile,jar=b.profile()
    print('Using verified NeoForge client',profile['clientVersion'],flush=True)
    mods.mkdir(exist_ok=True,parents=True)
    with zipfile.ZipFile(jar) as z:
        (CACHE/'materials.txt').write_text('\n'.join(Path(x).stem for x in z.namelist() if x.startswith('assets/minecraft/textures/block/') and x.endswith('.png')),encoding='utf-8')
    for name, path in b.dependency_files(jar.parent).items():
        shutil.copyfile(path,mods/name)
    b.STAGE=stage
    b.compile_modules(profile,mods,b.selected_modules())
    with (CACHE/"structure.txt").open('w',encoding='utf-8') as f:
        subprocess.run([h.JAVA,"-Dfile.encoding=UTF-8","--class-path",str(mods/b.MOD),HERE/'Export.java'],stdout=f,check=True)
    print('ART-LAB compiled from local HEAD',flush=True)
if __name__=='__main__':
    setup()
