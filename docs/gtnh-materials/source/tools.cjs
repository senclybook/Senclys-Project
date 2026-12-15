const sharp=require('sharp'), path=require('path')
const K=0x302c2a,N=0x494545,D=0x676768,B=0x8f9291,S=0xbfc3be,H=0xe9e8d9,M=0x8f674b,C=0xb67946,F=0xe2ab5c,Y=0xffdc87,A=0x654027,R=0x9f4230,L=0x342a24,V=0x455051,G=0x527676,T=0x82b2b2,U=0xb5d8cd,O=0x31564d,W=0x7cac77,P=0xc1d792
let img,xf
function start(){img=new Uint8Array(4096); xf=null}
function px(x,y,c){if(x<0||x>31||y<0||y>31)return;let i=(32*y+x)*4;img[i]=c>>16;img[i+1]=c>>8;img[i+2]=c;img[i+3]=255}
function fill(test,c){for(let y=0;y<32;y++)for(let x=0;x<32;x++){let a=x,b=y;if(xf){let [i,j]=xf; a=(x-i-y+j)*0.70710678; b=(x-i+y-j)*0.70710678}if(test(a,b))px(x,y,typeof c=='function'?c(a,b):c)}}
function rect(c,x,y,w,h,d=0){fill((a,b)=>a>=x&&a<x+w&&b>=y&&b<y+h&&Math.min(a-x,x+w-1-a)+Math.min(b-y,y+h-1-b)>=d,c)}
function poly(c,...points){fill((x,y)=>{x+=.5;y+=.5;let f=false;for(let i=0,j=points.length-2;i<points.length;j=i,i+=2){if((points[i+1]>y)!=(points[j+1]>y)&&x<points[i]+(points[j]-points[i])*(y-points[i+1])/(points[j+1]-points[i+1]))f=!f}return f},c)}
function oval(c,x,y,w,h=w){fill((a,b)=>((a-x)/w)**2+((b-y)/h)**2<=1,c)}
function metal(x,y,w,h,base=B,hi=S,shadow=D){rect(K,x,y,w,h,1);rect(shadow,x+1,y+1,w-2,h-2);rect(base,x+1,y+1,w-3,h-3);rect(hi,x+1,y+1,w-3,1);rect(hi,x+1,y+2,1,h-4)}
function save(name){const buf=Buffer.from(img);sharp(buf,{raw:{width:32,height:32,channels:4}}).png().toFile(path.resolve(__dirname,'../'+name+'.png'))}
function cell(){
  start()
  for(let x of [10,19]){rect(K,x,3,5,5);rect(S,x+1,4,3,3);rect(x==10?H:F,x+1,4,2,2)}
  rect(K,7,6,18,22,2);rect(D,8,7,16,20,1);rect(B,8,7,14,19,1)
  rect(S,8,8,2,17);rect(H,9,7,11,1)
  rect(N,8,10,16,14);rect(0x704230,9,11,14,12);rect(R,10,11,11,11);rect(0xc1623b,10,11,3,11)
  poly(0x633a2b,16,12,20,12,17,16,20,16,13,23,15,18,12,18)
  poly(Y,16,12,19,12,16,16,19,16,14,21,16,17,13,17)
  rect(S,9,24,12,1);rect(H,9,24,4,1);rect(D,22,8,1,2)
  save('power_cell')
}
function wrench(){
  start();xf=[15,16];rect(K,-15,-3,26,7,1);rect(D,-14,-2,25,5);rect(B,-14,-2,24,4);rect(S,-13,-2,24,2);rect(H,-12,-2,14,1)
  rect(N,-11,0,15,2);rect(D,-11,0,15,1)
  xf=null;oval(K,6,25,4.7);oval(B,6,25,3.65);oval(S,5.5,24.5,3);oval(N,6,25,2);oval(K,6,25,1.6);rect(D,5,24,2,1)
  poly(K,13,11,15,6,20,2,25,2,25,4,21,8,21,10,24,11,28,7,30,7,30,13,26,17,21,19,17,18,13,14)
  poly(D,14,11,16,6,20,3,24,3,19,8,20,11,24,13,29,8,29,12,25,16,20,18,15,14)
  poly(B,14,11,16,6,20,3,24,3,19,8,20,11,24,13,29,8,28,12,24,15,20,16,15,14)
  poly(S,14,11,16,6,20,3,24,3,19,8,18,12,21,15,18,15)
  poly(H,15,9,16,6,20,3,23,3,20,4)
  poly(S,22,13,24,13,29,8,27,13,24,15)
  save('wrench')
}
function visor(mk){
  start();rect(K,5,8,22,12,3);rect(N,6,9,20,9,2);rect(M,8,9,15,2)
  rect(L,2,12,28,9,1);rect(A,3,13,26,7);rect(C,3,13,24,2)
  rect(K,12,13,8,6,1);rect(D,13,14,6,3);rect(S,13,14,6,1)
  for(let x of [9,22]){
    let y=16
    if(mk){metal(x-3,6,7,6);rect(A,x-2,7,4,3);rect(F,x-1,7,2,2)}
    oval(K,x,y,6.6,7.5);oval(mk?M:B,x,y,5.8,6.5)
    oval(mk?F:S,x-1,y-1,4.9,5.8)
    oval(K,x,y,4.6,5.4);oval(mk?A:V,x,y,3.9,4.45)
    oval(mk?C:G,x,y+1,3.7,3.5)
    rect(mk?F:T,x-3,y-2,3,4,1);rect(mk?Y:U,x-2,y-3,3,2);rect(H,x-2,y-2,1,1)
    if(mk){rect(Y,x+1,y+2,2,1);rect(F,x+2,y+1,1,1)}
  }
  if(mk){rect(K,4,22,10,3,1);rect(K,17,22,10,3,1);rect(B,5,22,8,1);rect(B,18,22,8,1)}
  save(mk?'visor_mk2':'visor')
}
function term(){
  start();rect(K,21,2,3,11);rect(S,22,3,1,7);rect(K,20,6,5,5,1);rect(B,21,7,3,3);metal(8,6,7,6)
  metal(5,9,22,20);rect(H,6,10,11,1)
  rect(N,7,12,18,11,1);rect(0x243e35,8,13,16,9);rect(0x385f42,9,14,14,7)
  rect(W,10,15,6,1);rect(P,10,15,3,1);rect(W,10,17,10,1);rect(W,10,19,4,1);rect(P,17,19,3,1)
  rect(K,18,24,6,3);rect(R,19,24,4,2);rect(0xd57746,19,24,2,1)
  for(let x of [8,11,14])rect(N,x,24,2,3); save('terminal')
}
function probe(){
  start();xf=[15,16]
  rect(K,-15,-3,15,7,1);rect(N,-14,-2,14,5);rect(B,-14,-2,13,2)
  for(let x of [-12,-9,-6])rect(K,x,-2,1,5)
  for(let y of [-3,3]){rect(K,9,y-1.5,8,4);rect(C,10,y-.65,6,2);rect(Y,11,y-1,5,1)}
  rect(K,-6,-7,17,15,2);rect(D,-5,-6,15,13,1);rect(C,-5,-6,14,12,1);rect(F,-4,-6,12,2)
  rect(K,-4,-4,12,9,1);rect(0xccbf94,-3,-3,10,6);rect(0xeee3bd,-3,-3,10,2)
  rect(N,-2,-2,1,2);rect(N,5,-2,1,2);poly(R,0,3,4,-3,5,-3,2,3)
  save('line_probe')
}
function laser(mk){
  start();xf=[15,14]
  function cyl(x,w,r,a){rect(K,x,-r,w,2*r+1,1);rect((u,v)=>a[Math.min(a.length-1,Math.max(0,Math.floor((v+r-1)*a.length/(2*r-1))))],x+1,-r+1,w-2,r*2-1)}
  const steel=[S,H,B,B,D,N],iron=[B,D,N,N],brass=[Y,F,C,C,M,A]
  cyl(-15,31,3,iron);cyl(-15,4,4,steel);cyl(-12,8,4,iron)
  for(let x of [-10,-7])rect(K,x,-3,1,7)
  cyl(-6,5,6,steel);cyl(-3,12,6,mk?brass:steel)
  rect(K,-1,-2,8,4);rect(mk?F:T,0,-1,6,2)
  cyl(8,4,5,iron);cyl(11,5,4,steel);cyl(14,3,3,mk?brass:[U,T,G])
  if(mk){cyl(4,3,7,iron);for(let y of [-7,5]){rect(K,-3,y,13,3,1);rect(S,-2,y+1,10,1)}}
  save(mk?'extractor_mk2':'extractor')
}
cell();wrench();visor(false);visor(true);term();probe();laser(false);laser(true)
