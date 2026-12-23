package com.farabiai.mirror;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    static final int PICK_IMAGE = 42;
    ImageView preview;
    EditText prompt, server;
    Spinner style;
    TextView status;
    Uri selected;
    Bitmap result;
    ExecutorService worker = Executors.newSingleThreadExecutor();

    int dp(float v){ return (int)(v*getResources().getDisplayMetrics().density); }
    TextView label(String s,int size){ TextView t=new TextView(this); t.setText(s); t.setTextColor(Color.WHITE); t.setTextSize(size); return t; }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(9,9,20));
        getWindow().setNavigationBarColor(Color.rgb(9,9,20));
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(dp(22),dp(24),dp(22),dp(24));
        root.setBackgroundColor(Color.rgb(9,9,20)); scroll.addView(root);
        TextView title=label("MIRROR AI",30); title.setTypeface(null,1); root.addView(title);
        TextView sub=label("YOUR PHOTO. A NEW REALITY.",11); sub.setTextColor(Color.rgb(174,150,255)); root.addView(sub);
        preview=new ImageView(this); preview.setBackgroundColor(Color.rgb(28,25,47)); preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,dp(270)); pp.topMargin=dp(22); root.addView(preview,pp);
        Button choose=button("＋  CHOOSE PHOTO"); root.addView(choose); choose.setOnClickListener(v->{
            Intent i=new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI); i.setType("image/*"); startActivityForResult(i,PICK_IMAGE);
        });
        root.addView(label("STYLE",12));
        style=new Spinner(this); String[] styles={"Cinematic","Anime","Cyberpunk","Fantasy","Vintage","Watercolor"};
        ArrayAdapter<String> ad=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,styles); style.setAdapter(ad); root.addView(style);
        root.addView(label("DESCRIBE YOUR IMAGE",12));
        prompt=new EditText(this); prompt.setTextColor(Color.WHITE); prompt.setHintTextColor(0xff9992aa); prompt.setHint("A magical city at night..."); prompt.setMinLines(2); prompt.setGravity(Gravity.TOP); prompt.setBackgroundColor(0xff201d32); root.addView(prompt);
        root.addView(label("AI SERVER ADDRESS",12));
        server=new EditText(this); server.setSingleLine(true); server.setTextColor(Color.WHITE); server.setHintTextColor(0xff9992aa); server.setHint("http://YOUR-COLAB-SERVER:8000"); server.setText("http://10.0.2.2:8000"); server.setBackgroundColor(0xff201d32); root.addView(server);
        Button generate=button("✦  GENERATE WITH AI"); root.addView(generate); generate.setOnClickListener(v->generate());
        Button save=button("↓  SAVE RESULT"); root.addView(save); save.setOnClickListener(v->saveResult());
        status=label("Choose a photo to begin.",13); status.setTextColor(0xffbcb6ce); root.addView(status);
        TextView note=label("MIRROR AI Preview • Connect your own model server to generate images.",10); note.setTextColor(0xff777187); root.addView(note);
        setContentView(scroll);
    }
    Button button(String s){ Button b=new Button(this); b.setText(s); b.setTextColor(Color.WHITE); b.setAllCaps(false); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff6546c7)); LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(52)); p.topMargin=dp(12); p.bottomMargin=dp(8); b.setLayoutParams(p); return b; }
    @Override protected void onActivityResult(int r,int c,Intent d){ super.onActivityResult(r,c,d); if(r==PICK_IMAGE&&c==RESULT_OK&&d!=null){ selected=d.getData(); try(InputStream in=getContentResolver().openInputStream(selected)){ preview.setImageBitmap(BitmapFactory.decodeStream(in)); status.setText("Photo selected. Choose a style and generate."); }catch(Exception e){ status.setText("Could not open photo: "+e.getMessage()); } } }
    void generate(){
        if(selected==null){ status.setText("Please choose a photo first."); return; }
        String endpoint=server.getText().toString().trim();
        status.setText("Sending photo to MIRROR AI model...");
        worker.execute(()->{
            try{
                HttpURLConnection con=(HttpURLConnection)new URL(endpoint+"/generate").openConnection();
                con.setRequestMethod("POST"); con.setDoOutput(true); con.setConnectTimeout(20000); con.setReadTimeout(180000);
                String boundary="MirrorBoundary"+System.currentTimeMillis();
                con.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary);
                try(DataOutputStream out=new DataOutputStream(con.getOutputStream())){
                    part(out,boundary,"prompt",prompt.getText().toString()+"; "+style.getSelectedItem().toString()+" style");
                    out.writeBytes("--"+boundary+"\r\nContent-Disposition: form-data; name=\"image\"; filename=\"photo.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n");
                    Bitmap bmp; try(InputStream in=getContentResolver().openInputStream(selected)){ bmp=BitmapFactory.decodeStream(in); }
                    ByteArrayOutputStream bytes=new ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG,90,bytes); out.write(bytes.toByteArray());
                    out.writeBytes("\r\n--"+boundary+"--\r\n"); out.flush();
                }
                int code=con.getResponseCode(); InputStream response=(code>=200&&code<300)?con.getInputStream():con.getErrorStream();
                if(code<200||code>=300) throw new Exception("Server error "+code+": "+read(response));
                result=BitmapFactory.decodeStream(response);
                runOnUiThread(()->{ preview.setImageBitmap(result); status.setText("Generation complete. Save your result."); });
            }catch(Exception e){ runOnUiThread(()->status.setText("AI server unavailable: "+e.getMessage())); }
        });
    }
    void part(DataOutputStream o,String b,String name,String value)throws Exception{ o.writeBytes("--"+b+"\r\nContent-Disposition: form-data; name=\""+name+"\"\r\n\r\n"+value+"\r\n"); }
    String read(InputStream in)throws Exception{ ByteArrayOutputStream b=new ByteArrayOutputStream(); byte[] x=new byte[1024]; int n; while((n=in.read(x))>0)b.write(x,0,n); return b.toString("UTF-8"); }
    void saveResult(){
        if(result==null){ status.setText("There is no generated result to save yet."); return; }
        try{
            String name="MIRROR_AI_"+System.currentTimeMillis()+".png";
            android.content.ContentValues v=new android.content.ContentValues(); v.put(MediaStore.Images.Media.DISPLAY_NAME,name); v.put(MediaStore.Images.Media.MIME_TYPE,"image/png"); v.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/MirrorAI");
            Uri u=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
            try(OutputStream o=getContentResolver().openOutputStream(u)){ result.compress(Bitmap.CompressFormat.PNG,100,o); }
            status.setText("Saved to Pictures/MirrorAI.");
        }catch(Exception e){ status.setText("Save failed: "+e.getMessage()); }
    }
}
