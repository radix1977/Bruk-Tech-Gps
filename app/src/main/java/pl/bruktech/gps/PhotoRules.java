package pl.bruktech.gps;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class PhotoRules {
    private PhotoRules() {}
    static double distance(double a, double b, double c, double d) {
        double p = Math.toRadians(c-a), q = Math.toRadians(d-b);
        double h = Math.pow(Math.sin(p/2),2) + Math.cos(Math.toRadians(a))*Math.cos(Math.toRadians(c))*Math.pow(Math.sin(q/2),2);
        return 6371008.8 * 2 * Math.asin(Math.sqrt(Math.max(0, Math.min(1,h))));
    }
    static boolean inDates(LocalDateTime date, LocalDate from, LocalDate to) {
        return date != null && !date.toLocalDate().isBefore(from) && !date.toLocalDate().isAfter(to);
    }
    // Conservative UTC bounds cover EXIF local dates even when the timezone differs.
    static long indexStart(LocalDate from) { return from.minusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(); }
    static long indexEnd(LocalDate to) { return to.plusDays(2).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(); }
    static int percent(int done,int count) { return count<=0?100:(int)Math.min(100,Math.max(0,100L*done/count)); }
    static String exportName(int sequence, LocalDateTime date, String name) {
        String safe = name == null ? "zdjecie.jpg" : name.replaceAll("[\\\\/\\p{Cntrl}:*?\"<>|]", "_");
        if (safe.trim().isEmpty()) safe = "zdjecie.jpg";
        return String.format(Locale.ROOT,"%06d_%s_%s", sequence, date.format(DateTimeFormatter.ofPattern("HHmmss")), safe);
    }
    static String zipPath(int sequence, LocalDateTime date, String name) {
        return date.toLocalDate() + "/" + exportName(sequence, date, name);
    }
}
