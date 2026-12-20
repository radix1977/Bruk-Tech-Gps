package pl.bruktech.gps;
import java.time.*;
import java.io.*;
import java.util.zip.*;
public class PhotoRulesTest {
    static void check(boolean ok, String name) { if (!ok) throw new AssertionError(name); }
    public static void main(String[] args) throws Exception {
        double lat=52.540222, lon=17.629750;
        check(PhotoRules.distance(lat,lon,lat,lon)==0,"same point");
        double deg=180.0/Math.PI/6371008.8;
        check(PhotoRules.distance(lat,lon,lat+249*deg,lon)<250,"inside");
        check(PhotoRules.distance(lat,lon,lat+251*deg,lon)>250,"outside");
        check(Math.abs(PhotoRules.distance(lat,lon,lat+250*deg,lon)-250)<0.00001,"boundary");
        LocalDate start=LocalDate.parse("2026-06-01"), end=LocalDate.parse("2026-12-20");
        check(PhotoRules.inDates(start.atStartOfDay(),start,end),"first day");
        check(PhotoRules.inDates(end.atTime(23,59,59),start,end),"last day");
        check(!PhotoRules.inDates(start.minusDays(1).atTime(23,59),start,end),"before");
        check(!PhotoRules.inDates(end.plusDays(1).atStartOfDay(),start,end),"after");
        check(!PhotoRules.inDates(null,start,end),"missing date");
        check(PhotoRules.indexStart(start)==Instant.parse("2026-05-31T00:00:00Z").toEpochMilli(),"index lower buffer");
        check(PhotoRules.indexEnd(end)==Instant.parse("2026-12-22T00:00:00Z").toEpochMilli(),"index upper buffer");
        check(PhotoRules.percent(0,100)==0&&PhotoRules.percent(50,100)==50&&PhotoRules.percent(100,100)==100,"progress");
        check(PhotoRules.percent(0,0)==100,"empty");
        check(PhotoRules.percent(1,3)==33,"round down");
        String path=PhotoRules.zipPath(1,start.atTime(8,3,2),"../IMG.jpg");
        check(path.equals("2026-06-01/000001_080302_.._IMG.jpg"),"safe path");
        check(!PhotoRules.zipPath(2,start.atTime(8,3,2),"../IMG.jpg").equals(path),"unique names");
        byte[] original={1,2,3,4,5}; ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(bytes)){z.putNextEntry(new ZipEntry(path));z.write(original);z.closeEntry();}
        try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))){check(z.getNextEntry().getName().equals(path),"ZIP group");check(java.util.Arrays.equals(original,z.readAllBytes()),"ZIP bytes");}
        System.out.println("OK: testy odległości, zakresu dat, nazw i ZIP.");
    }
}
