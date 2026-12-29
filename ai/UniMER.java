package ink.scan;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Single grayscale line, black letterbox, ByteLevel vocabulary, incremental decoder. */
final class UniMER {
    static final int W=672,H=192;
    static float[] prepare(byte[] gray,int w,int h){return prepare(gray,w,h,0);}
    private static float[] prepare(byte[] gray,int w,int h,int pad){
        if(gray==null||w<8||h<6||(long)w*h!=gray.length)return null;
        int lo=255,hi=0;
        for(byte b:gray){lo=Math.min(lo,b&255);hi=Math.max(hi,b&255);}
        if(hi-lo<28)return null;
        double scale=Math.min((W-2*pad)/(double)w,(H-2*pad)/(double)h);
        int nx=Math.max(1,(int)Math.round(w*scale)),ny=Math.max(1,(int)Math.round(h*scale));
        float[] pixels=new float[W*H];Arrays.fill(pixels,-.7931f/.1738f);
        for(int j=0;j<ny;j++){
            double y=Math.max(0,(j+.5)*h/ny-.5);
            int a=(int)y*w,b=Math.min(a+w,(h-1)*w);double v=y-(int)y;
            for(int i=0;i<nx;i++){
                double x=Math.max(0,(i+.5)*w/nx-.5);
                int l=(int)x,r=Math.min(w-1,l+1);double u=x-l;
                double top=(gray[a+l]&255)*(1-u)+(gray[a+r]&255)*u;
                double bottom=(gray[b+l]&255)*(1-u)+(gray[b+r]&255)*u;
                int g=(int)Math.round((1-v)*top+v*bottom);
                pixels[((H-ny)/2+j)*W+(W-nx)/2+i]=(g/255f-.7931f)/.1738f;
            }
        }
        return pixels;
    }
    static final class Reader implements AutoCloseable {
        final OrtEnvironment env=OrtEnvironment.getEnvironment();
        final List<byte[]> pieces=new ArrayList<>();
        final OrtSession.SessionOptions opts=new OrtSession.SessionOptions();
        private OrtSession enc,dec;
        Reader(String encoder,String decoder,InputStream stream)throws Exception{
            boolean ready=false;
            try{
                DataInputStream input=new DataInputStream(new BufferedInputStream(stream));
                while(true){
                    int high=input.read();if(high<0)break;
                    byte[] text=new byte[high*256+input.readUnsignedByte()];input.readFully(text);pieces.add(text);
                }
                opts.setIntraOpNumThreads(3);opts.setInterOpNumThreads(1);
                opts.setMemoryPatternOptimization(false);
                enc=env.createSession(encoder,opts);
                dec=env.createSession(decoder,opts);
                ready=true;
            }finally{if(!ready)close();}
        }
        @Override public void close()throws OrtException{
            try{if(dec!=null)dec.close();}
            finally{try{if(enc!=null)enc.close();}finally{opts.close();}}
        }
        String[] read(byte[] gray,int w,int h)throws Exception{
            float[] original=prepare(gray,w,h);
            if(original==null)throw new IOException("Empty crop");
            String raw=decode(original);
            FormulaPass.Image clean=FormulaPass.clean(gray,w,h);
            String[] results;
            // Integrals often collapse to digits at full scale. Check the whole line
            // and an independent ink crop, retaining the unmodified image as a vote.
            if(FormulaPass.integralLike(raw)){
                String reduced=decode(prepare(gray,w,h,40));
                String medium=decode(prepare(gray,w,h,18));
                String trimmed=clean==null?null:decode(prepare(clean.data,clean.width,clean.height,32));
                results=FormulaPass.rank(reduced,raw,medium,trimmed);
                if(FormulaPass.needsRescue(results)){
                    FormulaPass.Image aligned=FormulaPass.focus(gray,w,h);
                    if(aligned!=null){
                        String retry=decode(prepare(aligned.data,aligned.width,aligned.height,42));
                        results=FormulaPass.rank(reduced,raw,medium,trimmed,retry);
                    }
                }
            }else if(raw!=null&&FormulaPass.key(raw).startsWith("\\frac")&&clean!=null){
                String full=decode(prepare(clean.withMargins(w),w,clean.height));
                String compact=decode(prepare(gray,w,h,22));
                results=FormulaPass.rank(full,raw,compact);
            }else{
                String trimmed=clean==null?null:decode(prepare(clean.data,clean.width,clean.height));
                String medium=decode(prepare(gray,w,h,12));
                results=FormulaPass.shortRank(raw,trimmed,medium);
            }
            if(results.length==0)throw new IOException("Incomplete formula");
            return results;
        }
        private String decode(float[] pixels)throws OrtException,IOException{
            if(pixels==null)return null;
            try(OnnxTensor page=OnnxTensor.createTensor(env,FloatBuffer.wrap(pixels),new long[]{1,1,H,W});
                OrtSession.Result memory=enc.run(Collections.singletonMap("pixels",page));
                OnnxTensor keys=OnnxTensor.createTensor(env,FloatBuffer.allocate(0),new long[]{8,1,16,0,16});
                OnnxTensor values=OnnxTensor.createTensor(env,FloatBuffer.allocate(0),new long[]{8,1,16,0,32})){
                Map<String,OnnxTensor> feeds=new HashMap<>();
                feeds.put("memory",(OnnxTensor)memory.get(0));
                OrtSession.Result prior=null;
                ByteArrayOutputStream line=new ByteArrayOutputStream();
                long token=0;
                try{
                    for(int i=0;i<160;i++){
                        feeds.put("past_keys",prior==null?keys:(OnnxTensor)prior.get(1));
                        feeds.put("past_values",prior==null?values:(OnnxTensor)prior.get(2));
                        try(OnnxTensor step=OnnxTensor.createTensor(env,LongBuffer.wrap(new long[]{token}),new long[]{1,1})){
                            feeds.put("token",step);
                            OrtSession.Result next=dec.run(feeds);
                            if(prior!=null)prior.close();
                            prior=next;
                        }
                        token=((OnnxTensor)prior.get(0)).getLongBuffer().get();
                        if(token==2){
                            String s=line.toString("UTF-8").trim();
                            if(s.isEmpty()||s.indexOf('\ufffd')>=0)break;
                            return s;
                        }
                        if(token<4||token>=pieces.size())break;
                        line.write(pieces.get((int)token));
                    }
                    return null;
                }finally{if(prior!=null)prior.close();}
            }
        }
    }
}
