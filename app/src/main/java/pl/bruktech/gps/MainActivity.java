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
    private Button scan, cancel, export, zipExport;
    private CheckBox fullScan;
    private volatile CancellationSignal scanSignal;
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
        final double lat,lon,radius; final LocalDate from,to; final boolean full;
        Filter(double a,double b,double r,LocalDate f,LocalDate t,boolean all){lat=a;lon=b;radius=r;from=f;to=t;full=all;}
    }
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(Color.rgb(27,42,35));return v;}
    private EditText field(LinearLayout parent,String title,String value,int type){
        parent.addView(text(title,14)); EditText e=new EditText(this);e.setSingleLine(true);e.setInputType(type);e.setText(value);parent.addView(e);return e;
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);
        ScrollView scroll=new ScrollView(this); LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(16),dp(20),dp(24));root.setBackgroundColor(Color.rgb(243,247,244));scroll.addView(root);setContentView(scroll);
        TextView heading=text("Bruk-Tech GPS 1.1",28);heading.setTypeface(null,android.graphics.Typeface.BOLD);root.addView(heading);
        root.addView(text("Dokumentacja zdjęciowa budów • lokalnie, bez internetu",15));
        int number=android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED;
        SharedPreferences prefs=getSharedPreferences("filters",MODE_PRIVATE);
        lat=field(root,"Szerokość GPS",prefs.getString("lat","52.5402222222"),number);lon=field(root,"Długość GPS",prefs.getString("lon","17.629750"),number);radius=field(root,"Promień [m]",prefs.getString("radius","250"),number);
        from=field(root,"Od (RRRR-MM-DD)",prefs.getString("from","2026-06-01"),android.text.InputType.TYPE_CLASS_TEXT);to=field(root,"Do (RRRR-MM-DD; puste = dzisiaj)",prefs.getString("to",""),android.text.InputType.TYPE_CLASS_TEXT);
        fullScan=new CheckBox(this);fullScan.setText("Pełne skanowanie (wolniejsze; także błędne daty indeksu)");fullScan.setChecked(prefs.getBoolean("full",false));root.addView(fullScan);
        scan=new Button(this);scan.setText("Skanuj zdjęcia");root.addView(scan);
        cancel=new Button(this);cancel.setText("Anuluj skanowanie");cancel.setVisibility(View.GONE);root.addView(cancel);
        export=new Button(this);export.setText("Kopiuj wyniki do folderów według dat");export.setEnabled(false);root.addView(export);
        zipExport=new Button(this);zipExport.setText("Zapisz ZIP według dat");zipExport.setEnabled(false);root.addView(zipExport);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.GONE);root.addView(progress);
        status=text("Zezwól na dostęp do wszystkich zdjęć oraz ich lokalizacji. Oryginały pozostaną bez zmian.",15);root.addView(status);
        listing=text("",14);listing.setTextIsSelectable(true);root.addView(listing);
        scan.setOnClickListener(v->requestScan());cancel.setOnClickListener(v->{CancellationSignal s=scanSignal;if(s!=null){cancel.setEnabled(false);status.setText("Anulowanie…");s.cancel();}});export.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);startActivityForResult(i,TREE);});
        zipExport.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/zip");i.putExtra(Intent.EXTRA_TITLE,"Bruk-Tech_GPS_"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))+".zip");startActivityForResult(i,ZIP);});
        android.text.TextWatcher invalidateResults=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){criteriaChanged();}
            public void afterTextChanged(android.text.Editable s){}
        };
        for(EditText e:new EditText[]{lat,lon,radius,from,to})e.addTextChangedListener(invalidateResults);
        fullScan.setOnCheckedChangeListener((v,checked)->criteriaChanged());
    }
    private void criteriaChanged(){
        if(busy)return;
        getSharedPreferences("filters",MODE_PRIVATE).edit().putString("lat",lat.getText().toString()).putString("lon",lon.getText().toString()).putString("radius",radius.getText().toString()).putString("from",from.getText().toString()).putString("to",to.getText().toString()).putBoolean("full",fullScan.isChecked()).apply();
        matches=Collections.emptyList();listing.setText("");status.setText("Zmieniono kryteria. Uruchom skanowanie ponownie.");setBusy(false);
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
    private Filter filter(){double a=num(lat),b=num(lon),r=num(radius);LocalDate f=LocalDate.parse(from.getText().toString().trim());String t=to.getText().toString().trim();LocalDate end=t.isEmpty()?LocalDate.now():LocalDate.parse(t);if(!Double.isFinite(a)||!Double.isFinite(b)||!Double.isFinite(r)||Math.abs(a)>90||Math.abs(b)>180||r<=0||end.isBefore(f))throw new IllegalArgumentException();if(f.getYear()<1900||end.getYear()>9999)throw new IllegalArgumentException();return new Filter(a,b,r,f,end,fullScan.isChecked());}
    private void setBusy(boolean b){busy=b;scan.setEnabled(!b);export.setEnabled(!b&&!matches.isEmpty());zipExport.setEnabled(!b&&!matches.isEmpty());if(b)getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);progress.setVisibility(b?View.VISIBLE:View.GONE);progress.setIndeterminate(true);cancel.setVisibility(b&&scanSignal!=null?View.VISIBLE:View.GONE);cancel.setEnabled(b&&scanSignal!=null);fullScan.setEnabled(!b);for(EditText e:new EditText[]{lat,lon,radius,from,to})e.setEnabled(!b);}
    private static LocalDateTime photoDate(ExifInterface ex,long taken){String s=ex.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);if(s!=null){try{return LocalDateTime.parse(s.trim(),EXIF_DATE);}catch(Exception ignored){}}return taken>0?LocalDateTime.ofInstant(Instant.ofEpochMilli(taken),ZoneId.systemDefault()):null;}
    private void startScan(){
        final Filter f;try{f=filter();}catch(Exception e){status.setText("Sprawdź współrzędne, promień i daty.");return;}
        matches=Collections.emptyList();listing.setText("");CancellationSignal signal=new CancellationSignal();scanSignal=signal;setBusy(true);
        status.setText("Wybieranie zdjęć z indeksu galerii…");worker.execute(()->scanMedia(f,signal));
    }
    private void scanProgress(CancellationSignal signal,int done,int count,int found){
        runOnUiThread(()->{if(scanSignal!=signal||signal.isCanceled())return;int percent=PhotoRules.percent(done,count);progress.setIndeterminate(false);progress.setMax(100);progress.setProgress(percent);status.setText("Skanowanie: "+percent+"% • "+done+" / "+count+" zdjęć\nPasuje: "+found);});
    }
    private void scanMedia(Filter f,CancellationSignal signal){
        ArrayList<Photo> found=new ArrayList<>();int total=0,noGps=0,noDate=0,errors=0,count=0;String fatal=null;
        ArrayList<Cursor> cursors=new ArrayList<>();ArrayList<Uri> bases=new ArrayList<>();
        try{
            String date=MediaStore.Images.Media.DATE_TAKEN;
            String selection=f.full?null:"("+date+" IS NULL OR "+date+" <= 0 OR ("+date+" >= ? AND "+date+" < ?))";
            String[] args=f.full?null:new String[]{Long.toString(PhotoRules.indexStart(f.from)),Long.toString(PhotoRules.indexEnd(f.to))};
            String[] cols={MediaStore.Images.Media._ID,MediaStore.Images.Media.DISPLAY_NAME,MediaStore.Images.Media.MIME_TYPE,date};
            for(String volume:MediaStore.getExternalVolumeNames(this)){
                signal.throwIfCanceled();Uri base=MediaStore.Images.Media.getContentUri(volume);
                Cursor c=getContentResolver().query(base,cols,selection,args,null,signal);
                if(c==null){errors++;continue;}cursors.add(c);bases.add(base);count+=c.getCount();
            }
            scanProgress(signal,0,count,0);long lastUpdate=0;
            for(int i=0;i<cursors.size();i++){
                Cursor c=cursors.get(i);Uri base=bases.get(i);
                while(c.moveToNext()){
                    signal.throwIfCanceled();total++;
                    Uri uri=ContentUris.withAppendedId(base,c.getLong(0));String name=c.getString(1),mime=c.getString(2);long taken=c.getLong(3);
                    try(InputStream in=getContentResolver().openInputStream(MediaStore.setRequireOriginal(uri))){
                        if(in==null)throw new IOException();ExifInterface ex=new ExifInterface(in);LocalDateTime dateTaken=photoDate(ex,taken);
                        if(dateTaken==null){noDate++;}
                        else if(PhotoRules.inDates(dateTaken,f.from,f.to)){
                            float[] gps=new float[2];
                            if(!ex.getLatLong(gps)||!Float.isFinite(gps[0])||!Float.isFinite(gps[1])||Math.abs(gps[0])>90||Math.abs(gps[1])>180){noGps++;}
                            else {double dist=PhotoRules.distance(f.lat,f.lon,gps[0],gps[1]);if(dist<=f.radius)found.add(new Photo(uri,name==null?"zdjecie.jpg":name,mime==null?"application/octet-stream":mime,dateTaken,dist));}
                        }
                    }catch(Exception e){errors++;}
                    long now=SystemClock.elapsedRealtime();if(now-lastUpdate>=150||total==count){scanProgress(signal,total,count,found.size());lastUpdate=now;}
                }
            }
        }catch(OperationCanceledException e){if(!signal.isCanceled())fatal="Przerwano odczyt indeksu";}
        catch(Exception e){fatal=e.getClass().getSimpleName();}
        finally{for(Cursor c:cursors)c.close();}
        found.sort(Comparator.comparing((Photo p)->p.date).thenComparing(p->p.name));
        final String report="Pasuje: "+found.size()+" / sprawdzono: "+total+" z "+count+" kandydatów\nBez GPS w zakresie dat: "+noGps+" • bez daty: "+noDate+" • błędy odczytu: "+errors+(fatal==null?"":"\nSkan niepełny: "+fatal);
        StringBuilder sb=new StringBuilder();LocalDate last=null;int shown=0;for(Photo p:found){if(shown++>=1000){sb.append("\n… pozostałe zdjęcia również znajdą się w eksporcie.");break;}if(!p.date.toLocalDate().equals(last)){last=p.date.toLocalDate();sb.append("\n").append(last).append("\n");}sb.append(p.date.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm:ss"))).append(" • ").append(Math.round(p.distance)).append(" m • ").append(p.name).append("\n");}
        final int checked=total;
        runOnUiThread(()->{if(scanSignal!=signal)return;scanSignal=null;if(signal.isCanceled()){matches=Collections.emptyList();listing.setText("");status.setText("Anulowano po sprawdzeniu "+checked+" zdjęć. Nie zapisano żadnych kopii.");}else{matches=found;status.setText(report);listing.setText(sb.toString());}setBusy(false);});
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
    @Override protected void onDestroy(){CancellationSignal s=scanSignal;scanSignal=null;if(s!=null)s.cancel();super.onDestroy();worker.shutdown();}
}
