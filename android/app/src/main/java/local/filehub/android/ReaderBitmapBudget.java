package local.filehub.android;

/** Five decoded pages must fit the viewer cache, including very tall scans and PDF pages. */
final class ReaderBitmapBudget {
    private ReaderBitmapBudget(){}
    static int sample(int width,int height,long pixels,int maxSide){
        int sample=1;
        while(sample<(1<<20)&&((long)Math.max(1,width/sample)*Math.max(1,height/sample)>pixels||Math.max(width,height)/sample>maxSide))sample*=2;
        return sample;
    }
    static int[] renderSize(int width,int height,long pixels,int maxSide){
        double scale=Math.min(1d,Math.min((double)maxSide/Math.max(width,height),Math.sqrt((double)pixels/Math.max(1L,(long)width*height))));
        return new int[]{Math.max(1,(int)(width*scale)),Math.max(1,(int)(height*scale))};
    }
}
