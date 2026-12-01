"""Persistent local pipe worker. Neural inference only; Fiji owns normalization/NMS."""
import sys,os,json,traceback,hashlib,time
protocol=sys.stdout
sys.stdout=sys.stderr
os.environ.setdefault('TF_CPP_MIN_LOG_LEVEL','2')
os.environ.setdefault('OMP_NUM_THREADS','6')
os.environ.setdefault('TF_NUM_INTRAOP_THREADS','6')
os.environ.setdefault('TF_NUM_INTEROP_THREADS','2')
import numpy as np
import tensorflow as tf
from stardist.models import StarDist2D
model_dir=os.path.join(os.path.dirname(os.path.abspath(__file__)),'model')
model=StarDist2D(None,name=os.path.basename(model_dir),basedir=os.path.dirname(model_dir))
cache_key=None
cache=None
for line in sys.stdin:
 try:
  req=json.loads(line);start=time.monotonic()
  if req.get('command')=='stop':break
  x=np.fromfile(req['input'],dtype='<f4').reshape(req['height'],req['width'])
  if not np.isfinite(x).all():raise ValueError('Nonfinite input')
  key=(x.shape,hashlib.sha256(x.tobytes()).hexdigest())
  hit=key==cache_key
  if not hit:
   # Full inference for ordinary slices; tile large fields to bound working memory.
   tiles=tuple(max(1,int(np.ceil(v/1024))) for v in x.shape)
   prob,dist=model.predict(x,axes='YX',normalizer=None,n_tiles=tiles,show_tile_progress=False)
   cache=(prob,dist,tiles);cache_key=key
  prob,dist,tiles=cache
  prob.astype('<f4').tofile(req['prefix']+'.prob')
  dist.transpose(2,0,1).astype('<f4').tofile(req['prefix']+'.dist')
  reply={'ok':True,'height':prob.shape[0],'width':prob.shape[1],'rays':dist.shape[-1],'grid_y':model.config.grid[0],'grid_x':model.config.grid[1],'cache_hit':hit,'seconds':time.monotonic()-start,'tiles':tiles,'tensorflow':tf.__version__,'devices':[d.name for d in tf.config.list_physical_devices()]}
 except Exception as e:
  traceback.print_exc();reply={'ok':False,'error':str(e)}
 protocol.write(json.dumps(reply)+'\n');protocol.flush()
