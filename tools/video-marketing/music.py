import numpy as np, json, wave
T=json.load(open('timing.json')); total=T['total']; sr=44100; n=int(total*sr); t=np.arange(n)/sr
bpm=118; beat=60/bpm; out=np.zeros(n)
def add(sig,start):
    i=int(start*sr); j=min(n,i+len(sig)); 
    if i<n: out[i:j]+=sig[:j-i]
def tone(f,d,kind='sine',a=0.005,r=0.2):
    x=np.arange(int(d*sr))/sr; 
    w=np.sin(2*np.pi*f*x) if kind=='sine' else 2*((f*x)%1)-1
    if kind=='pluck': w=(np.sin(2*np.pi*f*x)+0.4*np.sin(4*np.pi*f*x)+0.2*np.sin(6*np.pi*f*x))
    env=np.minimum(1,x/a)*np.exp(-x/r); return w*env
rng=np.random.default_rng(1)
# chords Am F C G, 1 bar each (4 beats)
roots=[57,53,60,55]; 
mid=lambda m:440*2**((m-69)/12)
nb=int(total/beat)+2
for b in range(nb):
    s=b*beat
    # kick
    x=np.arange(int(0.25*sr))/sr; k=np.sin(2*np.pi*(50+90*np.exp(-x*30))*x)*np.exp(-x*9); add(k*0.9,s)
    # hat offbeat
    h=rng.standard_normal(int(0.05*sr))*np.exp(-np.arange(int(0.05*sr))/sr*90); add(np.diff(h,prepend=0)*0.25,s+beat/2)
    if b%2==1: # clap
        c=rng.standard_normal(int(0.12*sr))*np.exp(-np.arange(int(0.12*sr))/sr*35); add(c*0.25,s)
    bar=(b//4)%4; r=roots[bar]
    # bass on 8ths
    for e in range(2):
        add(tone(mid(r-24),beat/2,'saw',0.005,0.18)*0.18, s+e*beat/2)
    # arp pluck 8ths
    ch=[0,4,7,12] if bar in(1,2,3) else [0,3,7,12]
    ch=[0,3,7,12] if bar==0 else [0,4,7,12]
    for e in range(2):
        add(tone(mid(r+12+ch[(b*2+e)%4]),0.35,'pluck',0.003,0.12)*0.17, s+e*beat/2)
    if b%4==0: # pad
        for iv in ch[:3]: add(tone(mid(r+iv),4*beat,'sine',0.4,2.5)*0.08, s)
# riser last 2.5s
rs=total-2.6; m=t>rs; x=(t[m]-rs)
out[m]+=rng.standard_normal(m.sum())*0.05*(x/2.6)**2
out/=np.max(np.abs(out)); out*=0.9
fade=np.minimum(1,(total-t)/1.2)*np.minimum(1,t/0.3); out*=fade
pcm=(out*32767).astype(np.int16)
w=wave.open('music.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr); w.writeframes(pcm.tobytes()); w.close()
