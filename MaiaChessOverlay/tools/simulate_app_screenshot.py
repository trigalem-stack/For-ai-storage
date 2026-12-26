import sys
import numpy as np, cv2, onnxruntime as ort, chess

# Сквозная симуляция конвейера приложения на снимке экрана:
# масштаб 900px -> Java-порт детектора бота -> Java-подготовка тензора -> CNN ->
# позиция (сторона = цвет внизу) -> ход -> кружок+стрелка как в ArrowOverlayView.
# Использование: python3 simulate_app_screenshot.py <screenshot.jpg> <out.png> [model.onnx]

SRC=sys.argv[1]
OUT=sys.argv[2]
MODEL=sys.argv[3] if len(sys.argv)>3 else 'app/src/main/assets/models/piece_classifier.onnx'
img=cv2.imread(SRC)
small=cv2.resize(img,(900,2000),interpolation=cv2.INTER_LINEAR)
H,W=small.shape[:2]
step=1
while max(W,H)//step>900: step+=1
samp=small[::step,::step]
thr=(samp>169).astype(np.float64)*255.0
gray=0.114*thr[:,:,0]+0.587*thr[:,:,1]+0.299*thr[:,:,2]
bh,bw=gray.shape
gr=np.gradient(gray,axis=0); gc=np.gradient(gray,axis=1)
hough_rows=np.clip(gr,0,None).sum(axis=1)*np.clip(-gr,0,None).sum(axis=1)
hough_cols=np.clip(gc,0,None).sum(axis=0)*np.clip(-gc,0,None).sum(axis=0)
def nms(arr,winsize=5):
    out=arr.copy(); n=arr.size
    for i in range(n):
        if i>0: lmax=arr[max(0,i-winsize):i].max()
        else: lmax=0
        if i<n-2:
            to=min(n-1,i+winsize)
            rmax=arr[i+1:to].max() if to>i+1 else None
        else: rmax=None
        if arr[i]<lmax: out[i]=0
        elif rmax is not None and arr[i]<=rmax: out[i]=0
    return out
def norm(a):
    m=a.max(); return a/m if m>0 else a*0
rn=norm(nms(hough_rows)); rn[rn<0.2]=0
cn=norm(nms(hough_cols)); cn[cn<0.2]=0
lines_y=np.where(rn)[0]; lines_x=np.where(cn)[0]
vals_y=rn[lines_y]; vals_x=cn[lines_x]
ERR=5
def all_sequences(seq):
    seqs=[]; n=len(seq)
    if n<7: return seqs
    for i in range(n-1):
        for j in range(i+1,n):
            dup=False
            for prev in seqs:
                for k in range(len(prev)-1):
                    if seq[i]==prev[k] and seq[j]==prev[k+1]: dup=True; break
                if dup: break
            if dup: continue
            d=int(seq[j]-seq[i])
            if d<ERR: continue
            s=[int(seq[i]),int(seq[j])]; target=s[-1]+d; guard=0
            while guard<n+2:
                guard+=1
                dists=np.abs(seq-target); bi=int(np.argmin(dists))
                if dists[bi]>=ERR: break
                nxt=int(seq[bi]); s.append(nxt); target=nxt+d
            if len(s)>=7: seqs.append(np.array(s))
    return seqs
def vals_of(vals,lines,seq):
    return np.array([vals[np.where(lines==v)[0][0]] if (lines==v).any() else 0.0 for v in seq])
def trim(seq,vals):
    s=list(seq); v=list(vals)
    if len(s)>9:
        while len(s)>7:
            if v[0]>v[-1]: s=s[:-1]; v=v[:-1]
            else: s=s[1:]; v=v[1:]
    return np.array(s),np.array(v)
def best(seqs,vals,lines):
    tr=[trim(s,vals_of(vals,lines,s)) for s in seqs]
    return tr[int(np.argmax([t[1].mean() for t in tr]))][0]
by=best(all_sequences(lines_y),vals_y,lines_y); bx=best(all_sequences(lines_x),vals_x,lines_x)
dy=int(np.median(np.diff(by))); dx=int(np.median(np.diff(bx)))
def cval(x,y): return gray[y,x] if 0<=x<bw and 0<=y<bh else 0.0
best_score=-1; rect=None
for xi in range(len(bx)-6):
    for yi in range(len(by)-6):
        rx0=int(bx[xi]-dx); ry0=int(by[yi]-dy); rx1=int(bx[xi+6]+dx); ry1=int(by[yi+6]+dy)
        subW,subH=rx1-rx0,ry1-ry0
        if subW<=0 or subH<=0: continue
        score=0.0
        for oy in range(64):
            sy=ry0+oy*subH//64; br=(oy//8)%2
            for ox in range(64):
                sx=rx0+ox*subW//64; bc=(ox//8)%2
                score+=(1.0 if (br+bc)%2==0 else -1.0)*cval(sx,sy)
        if abs(score)>best_score: best_score=abs(score); rect=(rx0,ry0,rx1,ry1)
rx0,ry0,rx1,ry1=rect
RX0,RY0,RX1,RY1=rx0*step,ry0*step,min(W,rx1*step+step-1),min(H,ry1*step+step-1)
print('detected rect in 900x2000:',(RX0,RY0,RX1,RY1))
RX0=max(0,RX0); RY0=max(0,RY0); RX1=min(W,RX1); RY1=min(H,RY1)
crop=small[RY0:RY1,RX0:RX1].copy()
ch,cw=crop.shape[:2]
# Java buildCnnInput (integer box) on BGR crop
out=np.zeros((64,3,48,48),dtype=np.float32)
for row in range(8):
    for col in range(8):
        x0=col*cw//8; y0=row*ch//8; x1=max(x0+1,(col+1)*cw//8); y1=max(y0+1,(row+1)*ch//8)
        for oy in range(48):
            sy0=y0+oy*(y1-y0)//48; sy1=max(sy0+1,y0+(oy+1)*(y1-y0)//48)
            for ox in range(48):
                sx0=x0+ox*(x1-x0)//48; sx1=max(sx0+1,x0+(ox+1)*(x1-x0)//48)
                m=crop[sy0:sy1,sx0:sx1].astype(np.float64).mean(axis=(0,1))
                out[row*8+col,:,oy,ox]=m/255.0
sess=ort.InferenceSession(MODEL,providers=['CPUExecutionProvider'])
logits=sess.run(None,{'squares':out})[0]
CL=["empty","wP","wN","wB","wR","wQ","wK","bP","bN","bB","bR","bQ","bK"]
idx=logits.argmax(axis=1)
grid=[[CL[idx[r*8+c]] for c in range(8)] for r in range(8)]
print('grid (white bottom):')
for r in grid: print(' '.join(f'{c:>2}' for c in r))
# grid -> board (white at bottom)
fen_rows=[]
sym={'wP':'P','wN':'N','wB':'B','wR':'R','wQ':'Q','wK':'K','bP':'p','bN':'n','bB':'b','bR':'r','bQ':'q','bK':'k'}
for r in grid:
    s=''; empty=0
    for c in r:
        if c=='empty': empty+=1
        else:
            if empty: s+=str(empty); empty=0
            s+=sym[c]
    if empty: s+=str(empty)
    fen_rows.append(s)
fen='/'.join(fen_rows)+' w - - 0 1'  # side = bottom color = white (правило старта)
print('FEN:',fen)
board=chess.Board(fen)
# depth-2 material search as stand-in for engine move choice
VAL={chess.PAWN:100,chess.KNIGHT:320,chess.BISHOP:330,chess.ROOK:500,chess.QUEEN:900,chess.KING:0}
def ev(b):
    s=0
    for sq,pc in b.piece_map().items():
        v=VAL[pc.piece_type]
        s+= v if pc.color==chess.WHITE else -v
    return s if b.turn==chess.WHITE else -s
def search(b,depth):
    if depth==0 or b.is_game_over(): return ev(b),None
    best=-10**9; bm=None
    for m in b.legal_moves:
        b.push(m); sc,_=search(b,depth-1); sc=-sc; b.pop()
        if sc>best: best=sc; bm=m
    return best,bm
best_sc,move=search(board,2)
cands=[]
for m in board.legal_moves:
    board.push(m); sc,_=search(board,1); board.pop()
    if -sc>=best_sc-30: cands.append(m)
def pref(m):
    b=0; to=m.to_square
    if to in (chess.D4,chess.E4,chess.D5,chess.E5): b+=15
    if board.piece_type_at(m.from_square)==chess.PAWN and abs(chess.square_rank(to)-chess.square_rank(m.from_square))==1: b+=10
    if board.piece_type_at(m.from_square)==chess.KNIGHT: b+=5
    return -b
cands.sort(key=pref)
move=cands[0]
print('chosen move:',board.san(move), move.uci())
# annotate like ArrowOverlayView: whitePerspective=true
board_w=RX1-RX0; board_h=RY1-RY0; cell=min(board_w,board_h)/8
fc=chess.square_file(move.from_square); fr=7-chess.square_rank(move.from_square)
tc=chess.square_file(move.to_square); tr=7-chess.square_rank(move.to_square)
fx=RX0+(fc+0.5)*board_w/8; fy=RY0+(fr+0.5)*board_h/8
tx=RX0+(tc+0.5)*board_w/8; ty=RY0+(tr+0.5)*board_h/8
ann=small.copy()
green=(0,180,60)
cv2.circle(ann,(int(tx),int(ty)),int(cell*0.46),green,-1)
cv2.line(ann,(int(fx),int(fy)),(int(tx),int(ty)),(0,0,0),int(cell*0.13),cv2.LINE_AA)
cv2.line(ann,(int(fx),int(fy)),(int(tx),int(ty)),green,int(cell*0.10),cv2.LINE_AA)
ang=np.arctan2(ty-fy,tx-fx); hl=cell*0.62; hw=cell*0.30
p1=(tx-hl*np.cos(ang)+hw*np.sin(ang), ty-hl*np.sin(ang)-hw*np.cos(ang))
p2=(tx-hl*np.cos(ang)-hw*np.sin(ang), ty-hl*np.sin(ang)+hw*np.cos(ang))
pts=np.array([[(tx,ty),p1,p2]],np.int32)
cv2.fillPoly(ann,pts,(0,0,0),cv2.LINE_AA); cv2.fillPoly(ann,pts,green,cv2.LINE_AA)
cv2.circle(ann,(int(fx),int(fy)),int(cell*0.47),(255,255,255),int(cell*0.09),cv2.LINE_AA)
cv2.circle(ann,(int(fx),int(fy)),int(cell*0.505),green,int(cell*0.055),cv2.LINE_AA)
cv2.imwrite(OUT,ann)
print('from cell center',(fx,fy),'to cell center',(tx,ty),'cell',cell)
print('saved',OUT)
