import json,subprocess
D='/downloads/'
files=['speech-20261201-121213-97a913a9','speech-20261201-121213 (1)-57875301','speech-20261201-121214-cf1367f7','speech-20261201-121214 (2)-4bc0eab6','speech-20261201-121214 (1)-84f89421','speech-20261201-121225-17fedcdd','speech-20261201-121218-dc6180eb','speech-20261201-121232-4f27007e']
durs=[float(subprocess.check_output(['ffprobe','-v','error','-show_entries','format=duration','-of','csv=p=0',D+f+'.wav']).decode()) for f in files]
t=0.5; ls=[]
for d in durs: ls.append(round(t,2)); t+=d+0.6
total=round(ls[-1]+durs[-1]+1.8,2)
json.dump({'files':[D+f+'.wav' for f in files],'durs':durs,'ls':ls,'total':total},open('timing.json','w'))
print(ls,total)
