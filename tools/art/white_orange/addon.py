"""Compile only the opt-in client visuals and never inject QA classes into the distributed jar."""
import json,subprocess,sys,zipfile,tempfile
from pathlib import Path
import dockyard
from setup import HERE,h,b,stage,CACHE
from collections import OrderedDict
MANIFEST='''modLoader="javafml"
loaderVersion="[4,)"
license="All Rights Reserved"
[[mods]]
modId="sencly_docks"
version="1.1.0"
displayName="天书工程 · 白橙工业外观"
description="工业多方块的成型外观、分层结构与工作动画。仅作用于本机显示。"
authors="Sencly"
[[dependencies.sencly_docks]]
modId="minecraft"
type="required"
versionRange="[1.21.1]"
side="CLIENT"
[[dependencies.sencly_docks]]
modId="neoforge"
type="required"
versionRange="[21.1.211,21.2)"
side="CLIENT"
[[dependencies.sencly_docks]]
modId="sencly"
type="required"
versionRange="[0.3.0,0.4.0)"
ordering="AFTER"
side="CLIENT"
'''
def rotate(txt):
    obj=json.loads(txt)
    spin=dict(zip(dockyard.FAC,('east','south','west','north','up','down')))
    for e in obj['elements']:
        a,y,c=e['from'];d,h,f=e['to']
        e['from']=[16-f,y,a];e['to']=[16-c,h,d]
        e['faces']={spin[k]:v for k,v in e['faces'].items()}
        for s,face in e['faces'].items():
            if 'cullface' in face:face['cullface']=s
    return json.dumps(obj,sort_keys=True,separators=(',',':'))
def data():
    shapes,rows=dockyard.compile_models()
    atlas={};lookup={};table=[]
    for k,txt in shapes.items():
        ids=[]
        original=txt
        for i in range(4):
            ids.append(atlas.setdefault(txt,len(atlas)))
            txt=rotate(txt)
        assert original==txt
        lookup[k]=ids
    for line in rows.splitlines():
        a=line.split();codes=[]
        for i in range(4):
            codes.extend([lookup[a[6]][i],lookup[a[7]][i]])
        table.append(' '.join(a[:6]+[a[8]]+list(map(str,codes))))
    print('Model count including rotations:',len(atlas))
    live={}
    for model,idx in list(atlas.items()):
        if not any('sencly_docks:block/'+t+'"' in model for t in ('stator','iris','hoist','crystal','readout')):continue
        texture=json.loads(model)
        swatches=texture['textures']
        for a,b in {'hoist':'motion','iris':'rotor','crystal':'scan','readout':'stream'}.items():
            if a in swatches:swatches[a]='sencly_docks:block/'+b
        if {'hoist','crystal','readout'} & swatches.keys():
            for element in texture['elements']:
                if any(v['texture'] in {'#hoist','#readout','#crystal'} for v in element['faces'].values()):element.update(light_emission=9,shade=False)
        job=json.dumps(texture,sort_keys=True,separators=(',',':'))
        start=model.replace('sencly_docks:block/stator"', 'sencly_docks:block/reserve"')
        if model!=start:
            del atlas[model]
            assert start not in atlas
            atlas[start]=idx
        live[idx]=atlas.setdefault(job,len(atlas))
    assert sorted(atlas.values())==list(range(len(atlas)))
    return atlas,str(len(atlas))+'\n'+' '.join(str(live.get(i,i)) for i in range(len(atlas)))+'\n'+'\n'.join(table)+'\n'
def bundle():
    b.STAGE=stage
    artifact=CACHE/'sencly-docks-white-orange.jar'
    atlas,table=data()
    with tempfile.TemporaryDirectory(dir=CACHE,ignore_cleanup_errors=True) as wd:
        t=Path(wd)
        h.javac(t,[HERE/'FreightFinish.java',HERE/'SiteReadout.java'],h.classpath(stage))
        sprites=t/'assets/sencly_docks/textures/block'
        subprocess.run([h.JAVA,'-Dfile.encoding=UTF-8',HERE/'DockTiles.java',sprites],check=True)
        assert {p.stem for p in sprites.glob('*.png')}==dockyard.TEXTURES|{'rotor','motion','reserve','scan','stream'}
        (t/'META-INF').mkdir()
        (t/'META-INF/neoforge.mods.toml').write_text(MANIFEST,encoding='utf-8')
        (t/'docks.txt').write_text(table,encoding='utf-8')
        with zipfile.ZipFile(artifact,'w',compression=zipfile.ZIP_DEFLATED) as z:
            for txt,index in atlas.items():z.writestr(f'assets/sencly_docks/models/block/dock/p{index}.json',txt)
            for f in sorted(t.rglob('*')):
                if f.is_file():z.write(f,f.relative_to(t).as_posix())
    print('Built',artifact.name,artifact.stat().st_size,'bytes',flush=True)
    return artifact
if __name__=='__main__':bundle()
