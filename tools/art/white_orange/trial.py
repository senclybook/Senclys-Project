from setup import *

def prep():
    b.STAGE=stage
    current=Path(tempfile.mkdtemp(prefix='test-',dir=CACHE))
    files=[HERE/('DockTrial.java' if '--docks' in sys.argv else 'ArtTrial.java'),ROOT/'tools/qa/current/TeamSeed.java',ROOT/'tools/qa/shared/Fixture.java']
    compiled=h.javac(current/'bin',files,h.classpath(stage))
    dst=current/"client"
    dst.mkdir()
    jars=dst/'mods'
    shutil.copytree(mods,jars)
    h.inject(jars,compiled)
    (dst/".sencly-qa").write_text("materials")
    shutil.copyfile(CACHE/'sencly-docks-white-orange.jar',jars/'sencly-docks-white-orange.jar')
    (CACHE/'latest.txt').write_text(current.name)
    print('Ready:',current.name,flush=True)
    return dst
def launch(dst):
    orig=h.launch
    def highres(work,args):
        args[args.index('--width')+1]='1632'
        args[args.index('--height')+1]='952'
        p=work/'options.txt'
        opts=p.read_text('utf-8').replace('renderDistance:5','renderDistance:7').replace('maxFps:45','maxFps:48')
        p.write_text(opts+'bobView:false\nclouds:fast\nentityShadows:true\n',encoding='utf-8')
        return orig(work,args)
    h.launch=highres
    client=h.client(dst,0,0,False)
    h.verdict(dst,client,430,'CLIENT')
if __name__=='__main__':
    if '--launch' in sys.argv:
        dst=CACHE/(CACHE/'latest.txt').read_text()/'client'
        assert dst.is_relative_to(CACHE) and not (dst/'saves').exists()
        launch(dst)
    else:prep()
