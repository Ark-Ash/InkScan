package ink.scan;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import java.io.*;

public class Share extends ContentProvider {
    public boolean onCreate(){return true;}
    private File file(Uri u){
        String n=u.getLastPathSegment();
        if(n==null||!n.matches("[a-f0-9-]{36}\\.pdf"))throw new SecurityException();
        return new File(getContext().getCacheDir(),n);
    }
    public String getType(Uri uri){return "application/pdf";}
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new SecurityException();
        return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    public Cursor query(Uri uri,String[] projection,String s,String[] a,String o){
        File f=file(uri);MatrixCursor c=new MatrixCursor(new String[]{"_display_name","_size"});c.addRow(new Object[]{uri.getQueryParameter("n"),f.length()});return c;
    }
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
