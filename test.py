import sys
import tempfile
from pocket import executable, Path, sp, probe, routes, dimensions

assert list(routes('auto', True, True)) == [(1,1),(0,1),(1,0),(0,0)]
assert dimensions(dict(width=1920,height=1080,side_data_list=[dict(rotation=90)]),1280)==(720,1280)
with tempfile.TemporaryDirectory() as folder:
    for size, audio, codec, expected in [('960x540',True,'h264',(640,360)),('540x960',False,'hevc',(360,640))]:
        src = Path(folder)/(size+'.mkv')
        dst = src.with_suffix('.mp4')
        cmd = [executable('ffmpeg'),'-v','error','-f','lavfi','-i','testsrc2=s='+size+':r=12']
        if audio:
            cmd += ['-f','lavfi','-i','sine=frequency=550']
        sp.run(cmd+['-t','1','-c:v','mpeg4',str(src)],check=True)
        run = [sys.executable,'pocket.py',str(src),str(dst),'--size','640','--codec',codec]
        sp.run(run,check=True)
        v,a = probe(dst)
        assert a==audio and v['codec_name']==codec and (v['width'],v['height'])==expected
        assert int(v['nb_frames'])==12
        sp.run([executable('ffmpeg'),'-v','error','-xerror','-i',str(dst),'-f','null','-'],check=True)
        before=dst.read_bytes()
        assert sp.run(run).returncode and dst.read_bytes()==before
print('OK')
