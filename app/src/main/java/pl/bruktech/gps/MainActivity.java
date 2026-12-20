package pl.bruktech.gps;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private EditText lat, lon, radius, from, to;
    private TextView status, listing;
    private Button scan, export, zipExport;
    private ProgressBar progress;
    private List<Photo> matches = Collections.emptyList();
    private boolean busy = false;
    private static final int PERMS = 10, TREE = 20, ZIP = 21;
    private static final DateTimeFormatter EXIF_DATE = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final class Photo {
        final Uri uri; final String name, mime; final LocalDateTime date; final double distance;
        Photo(Uri u,String n,String m,LocalDateTime d,double dist){uri=u;name=n;mime=m;date=d;distance=dist;}
    }
    private static final class Filter {
        final double lat,lon,radius; final LocalDate from,to;
        Filter(double a,double b,double r,LocalDate f,LocalDate t){lat=a;lon=b;radius=r;from=f;to=t;}
    }
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(Color.rgb(27,42,35));return v;}
    private EditText field(LinearLayout parent,String title,String value,int type){
        parent.addView(text(title,14)); EditText e=new EditText(this);e.setSingleLine(true);e.setInputType(type);e.setText(value);parent.addView(e);return e;
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);
        ScrollView scroll=new ScrollView(this); LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(16),dp(20),dp(24));root.setBackgroundColor(Color.rgb(243,247,244));scroll.addView(root);setContentView(scroll);
        TextView heading=text("Bruk-Tech GPS",28);heading.setTypeface(null,android.graphics.Typeface.BOLD);root.addView(heading);
        root.addView(text("Dokumentacja zdjęciowa budów • lokalnie, bez internetu",15));
        int number=android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED;
        lat=field(root,"Szerokość GPS", "52.5402222222",number);lon=field(root,"Długość GPS","17.629750",number);radius=field(root,"Promień [m]","250",number);
        from=field(root,"Od (RRRR-MM-DD)","2026-06-01",1);to=field(root,"Do (RRRR-MM-DD; puste = dzisiaj)","",1);
        scan=new Button(this);scan.setText("Skanuj zdjęcia");root.addView(scan);
        export=new Button(this);export.setText("Kopiuj wyniki do folderów według dat");export.setEnabled(false);root.addView(export);
        zipExport=new Button(this);zipExport.setText("Zapisz ZIP według dat");zipExport.setEnabled(false);root.addView(zipExport);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.GONE);root.addView(progress);
        status=text("Zezwól na dostęp do wszystkich zdjęć oraz ich lokalizacji. Oryginały pozostaną bez zmian.",15);root.addView(status);
        listing=text("",14);listing.setTextIsSelectable(true);root.addView(listing);
        scan.setOnClickListener(v->requestScan());export.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);startActivityForResult(i,TREE);});
        zipExport.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/zip");i.putExtra(Intent.EXTRA_TITLE,"Bruk-Tech_GPS_"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))+".zip");startActivityForResult(i,ZIP);});
        android.text.TextWatcher invalidateResults=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){if(!busy&&!matches.isEmpty()){matches=Collections.emptyList();listing.setText("");status.setText("Zmieniono kryteria. Uruchom skanowanie ponownie.");setBusy(false);}}
            public void afterTextChanged(android.text.Editable s){}
        };
        for(EditText e:new EditText[]{lat,lon,radius,from,to})e.addTextChangedListener(invalidateResults);
    }
    private boolean granted(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    private String mediaPermission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_IMAGES:Manifest.permission.READ_EXTERNAL_STORAGE;}
    private void requestScan(){
        if(busy)return;
        if(!granted(mediaPermission())||!granted(Manifest.permission.ACCESS_MEDIA_LOCATION)){
            ArrayList<String> p=new ArrayList<>();p.add(mediaPermission());if(Build.VERSION.SDK_INT>=34)p.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);p.add(Manifest.permission.ACCESS_MEDIA_LOCATION);requestPermissions(p.toArray(new String[0]),PERMS);
        }else startScan();
    }
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] g){super.onRequestPermissionsResult(req,p,g);if(req==PERMS){
        if(!granted(mediaPermission())||!granted(Manifest.permission.ACCESS_MEDIA_LOCATION)){status.setText("Brak pełnego dostępu do zdjęć lub lokalizacji. W ustawieniach aplikacji zezwól na wszystkie zdjęcia i dostęp do lokalizacji zdjęć, a następnie ponów skanowanie.");return;}startScan();}}
    private double num(EditText e){return Double.parseDouble(e.getText().toString().trim().replace(',','.'));}
    private Filter filter(){double a=num(lat),b=num(lon),r=num(radius);LocalDate f=LocalDate.parse(from.getText().toString().trim());String t=to.getText().toString().trim();LocalDate end=t.isEmpty()?LocalDate.now():LocalDate.parse(t);if(!Double.isFinite(a)||!Double.isFinite(b)||!Double.isFinite(r)||Math.abs(a)>90||Math.abs(b)>180||r<=0||end.isBefore(f))throw new IllegalArgumentException();return new Filter(a,b,r,f,end);}
    private void setBusy(boolean b){busy=b;scan.setEnabled(!b);export.setEnabled(!b&&!matches.isEmpty());zipExport.setEnabled(!b&&!matches.isEmpty());if(b)getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);progress.setVisibility(b?View.VISIBLE:View.GONE);for(EditText e:new EditText[]{lat,lon,radius,from,to})e.setEnabled(!b);}
    private static LocalDateTime photoDate(ExifInterface ex,long taken){String s=ex.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);if(s!=null){try{return LocalDateTime.parse(s.trim(),EXIF_DATE);}catch(Exception ignored){}}return taken>0?LocalDateTime.ofInstant(Instant.ofEpochMilli(taken),ZoneId.systemDefault()):null;}
    private void startScan(){final Filter f;try{f=filter();}catch(Exception e){status.setText("Sprawdź współrzędne, promień i daty.");return;}matches=Collections.emptyList();listing.setText("");setBusy(true);status.setText("Skanowanie pamięci telefonu…");worker.execute(()->scanMedia(f));}
    private void scanMedia(Filter f){ArrayList<Photo> found=new ArrayList<>();int total=0,noGps=0,noDate=0,errors=0;String fatal=null;
        try{for(String volume:MediaStore.getExternalVolumeNames(this)){
            Uri base=MediaStore.Images.Media.getContentUri(volume);String[] cols={MediaStore.Images.Media._ID,MediaStore.Images.Media.DISPLAY_NAME,MediaStore.Images.Media.MIME_TYPE,MediaStore.Images.Media.DATE_TAKEN};
            try(Cursor c=getContentResolver().query(base,cols,null,null,null)){if(c==null){errors++;continue;}while(c.moveToNext()){
                total++;if(total%100==0){final int n=total,k=found.size();runOnUiThread(()->status.setText("Sprawdzono: "+n+" • pasuje: "+k));}Uri uri=ContentUris.withAppendedId(base,c.getLong(0));String name=c.getString(1),mime=c.getString(2);long taken=c.getLong(3);
                try(InputStream in=getContentResolver().openInputStream(MediaStore.setRequireOriginal(uri))){if(in==null)throw new IOException();ExifInterface ex=new ExifInterface(in);LocalDateTime date=photoDate(ex,taken);if(date==null){noDate++;continue;}if(!PhotoRules.inDates(date,f.from,f.to))continue;
                    float[] gps=new float[2];if(!ex.getLatLong(gps)){noGps++;continue;}if(!Float.isFinite(gps[0])||!Float.isFinite(gps[1])||Math.abs(gps[0])>90||Math.abs(gps[1])>180){noGps++;continue;}double dist=PhotoRules.distance(f.lat,f.lon,gps[0],gps[1]);if(dist<=f.radius)found.add(new Photo(uri,name==null?"zdjecie.jpg":name,mime==null?"application/octet-stream":mime,date,dist));
                }catch(Exception e){errors++;}
            }}
        }}catch(Exception e){fatal=e.getClass().getSimpleName();}
        found.sort(Comparator.comparing((Photo p)->p.date).thenComparing(p->p.name));final String report="Pasuje: "+found.size()+" / sprawdzono: "+total+"\nBez GPS w zakresie dat: "+noGps+" • bez daty: "+noDate+" • błędy odczytu: "+errors+(fatal==null?"":"\nSkan niepełny: "+fatal);
        StringBuilder sb=new StringBuilder();LocalDate last=null;int shown=0;for(Photo p:found){if(shown++>=1000){sb.append("\n… pozostałe zdjęcia również znajdą się w eksporcie.");break;}if(!p.date.toLocalDate().equals(last)){last=p.date.toLocalDate();sb.append("\n").append(last).append("\n");}sb.append(p.date.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm:ss"))).append(" • ").append(Math.round(p.distance)).append(" m • ").append(p.name).append("\n");}
        runOnUiThread(()->{matches=found;status.setText(report);listing.setText(sb.toString());setBusy(false);});
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null||busy||matches.isEmpty())return;
        Uri target=data.getData();List<Photo> selected=new ArrayList<>(matches);
        if(req==TREE){setBusy(true);status.setText("Kopiowanie oryginałów…");worker.execute(()->copyPhotos(target,selected));}
        else if(req==ZIP){setBusy(true);status.setText("Tworzenie ZIP…");worker.execute(()->writeZip(target,selected));}
    }
    private void writeZip(Uri target,List<Photo> selected){
        int ok=0,skipped=0;String fatal=null;
        try(OutputStream raw=getContentResolver().openOutputStream(target,"w")){
            if(raw==null)throw new IOException("Brak dostępu do pliku docelowego");
            try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(raw))){
                zip.setLevel(0);byte[] buffer=new byte[128*1024];
                for(int index=0;index<selected.size();index++){
                    Photo p=selected.get(index);InputStream source;
                    try{source=getContentResolver().openInputStream(MediaStore.setRequireOriginal(p.uri));if(source==null)throw new IOException();}
                    catch(Exception e){skipped++;continue;}
                    try(InputStream in=source){
                        ZipEntry entry=new ZipEntry(PhotoRules.zipPath(index+1,p.date,p.name));
                        entry.setTime(p.date.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
                        zip.putNextEntry(entry);int n;while((n=in.read(buffer))!=-1)zip.write(buffer,0,n);zip.closeEntry();ok++;
                    }
                    if((index+1)%20==0){final int done=index+1;runOnUiThread(()->status.setText("ZIP: "+done+" / "+selected.size()));}
                }
            }
        }catch(Exception e){fatal=e.getClass().getSimpleName();}
        if(fatal!=null){boolean deleted=false;try{deleted=DocumentsContract.deleteDocument(getContentResolver(),target);}catch(Exception ignored){}
            final String message="Nie udało się zapisać pełnego ZIP: "+fatal+(deleted?". Niepełny plik usunięto.":". Plik może być niepełny — usuń go ręcznie.")+" Oryginały pozostały na miejscu.";
            runOnUiThread(()->{status.setText(message);setBusy(false);});return;}
        final String report="ZIP zapisany: "+ok+" / "+selected.size()+" • pominięto (brak odczytu): "+skipped+"\nOryginały pozostały na miejscu.";
        runOnUiThread(()->{status.setText(report);setBusy(false);});
    }
    private void copyPhotos(Uri tree,List<Photo> selected){int ok=0,failed=0;String fatal=null;try{
        Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));Uri folder=DocumentsContract.createDocument(getContentResolver(),parent,DocumentsContract.Document.MIME_TYPE_DIR,"Bruk-Tech_GPS_"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")));if(folder==null)throw new IOException("Nie można utworzyć folderu");Map<LocalDate,Uri> dirs=new HashMap<>();
        for(Photo p:selected){Uri dest=null;try{LocalDate day=p.date.toLocalDate();Uri dir=dirs.get(day);if(dir==null){dir=DocumentsContract.createDocument(getContentResolver(),folder,DocumentsContract.Document.MIME_TYPE_DIR,day.toString());if(dir==null)throw new IOException();dirs.put(day,dir);}String name=PhotoRules.exportName(ok+failed+1,p.date,p.name);
            dest=DocumentsContract.createDocument(getContentResolver(),dir,p.mime,name);if(dest==null)throw new IOException();try(InputStream in=getContentResolver().openInputStream(MediaStore.setRequireOriginal(p.uri));OutputStream out=getContentResolver().openOutputStream(dest,"w")){if(in==null||out==null)throw new IOException();byte[] buffer=new byte[128*1024];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);}ok++;
        }catch(Exception e){failed++;if(dest!=null)try{DocumentsContract.deleteDocument(getContentResolver(),dest);}catch(Exception ignored){}}
            if((ok+failed)%20==0){final int n=ok+failed;runOnUiThread(()->status.setText("Kopiowanie: "+n+" / "+selected.size()));}
        }
    }catch(Exception e){fatal=e.getClass().getSimpleName();}final String report="Skopiowano: "+ok+" / "+selected.size()+" • błędy: "+failed+(fatal==null?"":"\nEksport przerwany: "+fatal)+"\nOryginały pozostały na miejscu.";runOnUiThread(()->{status.setText(report);setBusy(false);});}
    @Override protected void onDestroy(){super.onDestroy();worker.shutdown();}
}
