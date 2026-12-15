package dev.h2apk;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Adler32;

final class ApkBuilder {
    static final int MIN_SDK = 24;
    static final int TARGET_SDK = 33;
    static final String ACTIVITY = "a.a";
    private static final Pattern PKG = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    private static final Pattern VER = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){0,2}");

    private static final int FL = Pattern.CASE_INSENSITIVE;
    private static final Pattern DOCTYPE = Pattern.compile("<!doctype\\s+html", FL);
    private static final Pattern TITLE = Pattern.compile("<title[^>]*>([^<]{0,200})</title>", FL);
    private static final Pattern SCRIPT = Pattern.compile("<script\\b", FL);
    private static final Pattern STYLE = Pattern.compile("<style\\b", FL);
    private static final Pattern LINK = Pattern.compile("<link\\b", FL);
    private static final Pattern IMG = Pattern.compile("<img\\b", FL);
    private static final Pattern IFRAME = Pattern.compile("<iframe\\b", FL);
    private static final Pattern CANVAS = Pattern.compile("<canvas\\b", FL);
    private static final Pattern FORM = Pattern.compile("<form\\b", FL);
    private static final Pattern URL = Pattern.compile("https?://([A-Za-z0-9.-]+)");

    private ApkBuilder() {
    }

    static void checkPackage(String pkg) throws BuildException {
        if (pkg.isEmpty()) {
            throw new BuildException("Введите имя пакета, например com.example.app");
        }
        if (pkg.length() > 200 || !PKG.matcher(pkg).matches()) {
            throw new BuildException("Некорректное имя пакета «" + pkg
                    + "»: нужно минимум два сегмента через точку, каждый начинается с латинской буквы"
                    + " и содержит только латиницу, цифры и «_»");
        }
    }

    static long versionCode(String version) throws BuildException {
        if (version.isEmpty()) {
            throw new BuildException("Введите версию, например 1.0");
        }
        if (!VER.matcher(version).matches()) {
            throw new BuildException("Некорректная версия «" + version
                    + "»: допустим вид 1, 1.0 или 1.2.3 (каждое число до 3 цифр)");
        }
        String[] p = version.split("\\.");
        long code = 0;
        for (int i = 0; i < 3; i++) {
            code = code * 1000 + (i < p.length ? Integer.parseInt(p[i]) : 0);
        }
        return Math.max(code, 1);
    }

    static byte[] manifest(String label, String pkg, String version) throws BuildException {
        return manifest(label, pkg, version, Journal.NONE);
    }

    static byte[] manifest(String label, String pkg, String version, Journal j) throws BuildException {
        long code = versionCode(version);
        Axml.E intent = new Axml.E("intent-filter")
                .add(new Axml.E("action", Axml.A.str("name", 0x01010003, "android.intent.action.MAIN")))
                .add(new Axml.E("category", Axml.A.str("name", 0x01010003, "android.intent.category.LAUNCHER")));
        Axml.E activity = new Axml.E("activity",
                Axml.A.str("name", 0x01010003, ACTIVITY),
                Axml.A.hex("configChanges", 0x0101001f, 0xfb0),
                Axml.A.bool("exported", 0x01010010, true))
                .add(intent);
        Axml.E app = new Axml.E("application",
                Axml.A.str("label", 0x01010001, label),
                Axml.A.ref("icon", 0x01010002, Arsc.ICON_ID),
                Axml.A.bool("usesCleartextTraffic", 0x010104ec, true))
                .add(activity);
        Axml.E root = new Axml.E("manifest",
                Axml.A.str("package", 0, pkg),
                Axml.A.dec("versionCode", 0x0101021b, code),
                Axml.A.str("versionName", 0x0101021c, version))
                .add(new Axml.E("uses-sdk",
                        Axml.A.dec("minSdkVersion", 0x0101020c, MIN_SDK),
                        Axml.A.dec("targetSdkVersion", 0x01010270, TARGET_SDK)))
                .add(new Axml.E("uses-permission",
                        Axml.A.str("name", 0x01010003, "android.permission.INTERNET")))
                .add(app);
        return Axml.build(root, j);
    }

    private static long u32(byte[] b, int o) {
        return (b[o] & 0xffL) | (b[o + 1] & 0xffL) << 8 | (b[o + 2] & 0xffL) << 16 | (b[o + 3] & 0xffL) << 24;
    }

    private static void inspectDex(byte[] d, Journal j) throws BuildException {
        if (d.length < 0x70 || d[0] != 'd' || d[1] != 'e' || d[2] != 'x' || d[3] != '\n') {
            throw new BuildException("Повреждён шаблон DEX внутри конструктора: неверная сигнатура");
        }
        String ver = "" + (char) d[4] + (char) d[5] + (char) d[6];
        j.f("dex", "сигнатура dex\\n%s\\0, размер файла %d байт (в заголовке %d)", ver, d.length, u32(d, 32));
        if (u32(d, 32) != d.length) {
            throw new BuildException("Повреждён шаблон DEX внутри конструктора: размер не совпадает с заголовком");
        }
        Adler32 ad = new Adler32();
        ad.update(d, 12, d.length - 12);
        long stored = u32(d, 8);
        j.f("dex", "контрольная сумма Adler-32: в заголовке %08x, вычислена %08x -> %s", stored, ad.getValue(),
                stored == ad.getValue() ? "совпала" : "НЕ СОВПАЛА");
        if (stored != ad.getValue()) {
            throw new BuildException("Повреждён шаблон DEX внутри конструктора: контрольная сумма не совпала");
        }
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-1");
            sha.update(d, 32, d.length - 32);
            byte[] calc = sha.digest();
            byte[] have = new byte[20];
            System.arraycopy(d, 12, have, 0, 20);
            boolean ok = java.util.Arrays.equals(calc, have);
            j.f("dex", "SHA-1 подпись: %s -> %s", Journal.hex(have), ok ? "совпала" : "НЕ СОВПАЛА");
            if (!ok) {
                throw new BuildException("Повреждён шаблон DEX внутри конструктора: SHA-1 не совпал");
            }
        } catch (GeneralSecurityException e) {
            throw new BuildException("SHA-1 недоступен: " + e.getMessage(), e);
        }
        j.f("dex", "таблицы: строк %d, типов %d, прототипов %d, полей %d, методов %d, классов %d",
                u32(d, 56), u32(d, 64), u32(d, 72), u32(d, 80), u32(d, 88), u32(d, 96));
        j.f("dex", "класс-шаблон %s: Activity с WebView, JS и DOM storage, загрузка file:///android_asset/index.html, кнопка «назад» ходит по истории",
                "a.a");
    }

    private static int count(String s, Pattern p) {
        Matcher m = p.matcher(s);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    private static void inspectHtml(String h, byte[] bytes, Journal j) {
        int lines = 1;
        int nonAscii = 0;
        int longest = 0;
        int cur = 0;
        for (int i = 0; i < h.length(); i++) {
            char c = h.charAt(i);
            if (c == '\n') {
                lines++;
                longest = Math.max(longest, cur);
                cur = 0;
            } else {
                cur++;
            }
            if (c > 127) {
                nonAscii++;
            }
        }
        longest = Math.max(longest, cur);
        j.f("html", "строк %d, самая длинная %d символов, не-ASCII символов %d, символов всего %d, байт UTF-8 %d",
                lines, longest, nonAscii, h.length(), bytes.length);
        try {
            j.f("html", "SHA-256 содержимого: %s", sha256(bytes));
        } catch (GeneralSecurityException e) {
            j.d("html", "SHA-256 недоступен: " + e.getMessage());
        }
        j.f("html", "начало: %s", Journal.clip(h.trim(), 80));
        String head = h.length() > 65536 ? h.substring(0, 65536) : h;
        boolean doctype = DOCTYPE.matcher(head).find();
        Matcher t = TITLE.matcher(head);
        j.f("html", "doctype: %s, charset: %s, <title>: %s", doctype ? "есть" : "нет",
                head.toLowerCase(Locale.ROOT).contains("charset") ? "указан" : "не указан",
                t.find() ? "\"" + Journal.clip(t.group(1).trim(), 60) + "\"" : "нет");
        j.f("html", "теги: script %d, style %d, link %d, img %d, iframe %d, canvas %d, form %d",
                count(h, SCRIPT), count(h, STYLE), count(h, LINK), count(h, IMG), count(h, IFRAME),
                count(h, CANVAS), count(h, FORM));
        Set<String> hosts = new LinkedHashSet<>();
        int urls = 0;
        Matcher u = URL.matcher(h);
        while (u.find()) {
            urls++;
            if (hosts.size() < 6) {
                hosts.add(u.group(1));
            }
        }
        if (urls == 0) {
            j.d("html", "внешних http(s)-адресов нет: приложение работает офлайн");
        } else {
            j.f("html", "внешних http(s)-адресов: %d, первые хосты: %s (нужен INTERNET, он выдан)", urls, hosts);
        }
        if (!doctype) {
            j.d("html", "предупреждение: нет <!DOCTYPE html>, WebView откроет страницу в режиме совместимости");
        }
        if (bytes.length > 1 << 20) {
            j.f("html", "предупреждение: HTML %d КБ, APK получится крупным", bytes.length / 1024);
        }
    }

    private static String sha256(byte[] d) throws GeneralSecurityException {
        return Journal.hex(MessageDigest.getInstance("SHA-256").digest(d));
    }

    static byte[] build(String label, String pkg, String version, String html, byte[] icon, byte[] dex,
                        Signer signer) throws BuildException {
        return build(label, pkg, version, html, icon, dex, signer, Journal.NONE);
    }

    static byte[] build(String label, String pkg, String version, String html, byte[] icon, byte[] dex,
                        Signer signer, Journal j) throws BuildException {
        return build(label, pkg, version, html, icon, 144, dex, signer, j);
    }

    static byte[] build(String label, String pkg, String version, String html, byte[] icon, int iconPx, byte[] dex,
                        Signer signer, Journal j) throws BuildException {
        label = label.trim();
        pkg = pkg.trim();
        version = version.trim();
        j.f("вход", "название \"%s\", пакет %s, версия %s", Journal.clip(label, 60), pkg, version);
        j.f("вход", "HTML: %d символов, иконка: %d байт, шаблон DEX: %d байт", html.length(),
                icon == null ? 0 : icon.length, dex == null ? 0 : dex.length);
        j.f("вход", "minSdk %d (Android 7.0), targetSdk %d, разрешения: INTERNET", MIN_SDK, TARGET_SDK);
        if (label.isEmpty()) {
            throw new BuildException("Введите название приложения");
        }
        j.d("проверка", "название: не пустое");
        checkPackage(pkg);
        j.f("проверка", "пакет %s: допустимое имя, сегментов: %d", pkg, pkg.split("\\.").length);
        long code = versionCode(version);
        String[] vp = version.split("\\.");
        j.f("версия", "versionName %s -> versionCode %d (частей в версии: %d; код = major*1e6 + minor*1e3 + patch)", version, code, vp.length);
        if (html.trim().isEmpty()) {
            throw new BuildException("Вставьте HTML-код или импортируйте файл");
        }
        j.d("проверка", "HTML: не пустой");
        if (icon == null || icon.length == 0) {
            throw new BuildException("Не удалось подготовить иконку");
        }
        if (dex == null || dex.length < 0x70) {
            throw new BuildException("Повреждён шаблон DEX внутри конструктора");
        }
        boolean webp = icon.length > 12 && icon[0] == 'R' && icon[1] == 'I' && icon[2] == 'F' && icon[3] == 'F'
                && icon[8] == 'W' && icon[9] == 'E' && icon[10] == 'B' && icon[11] == 'P';
        j.f("иконка", "%d байт, контейнер %s, будет записана как res/i и привязана к ресурсу 0x%08x",
                icon.length, webp ? "RIFF/WebP" : "неизвестный (первые байты " + Journal.hex(icon, 8) + ")", Arsc.ICON_ID);
        long tCheck = j.elapsedMs();
        inspectDex(dex, j);
        long tDex = j.elapsedMs();
        String prepared = Html.prepare(html);
        byte[] htmlBytes = prepared.getBytes(StandardCharsets.UTF_8);
        inspectHtml(prepared, htmlBytes, j);
        if (prepared.equals(html)) {
            j.f("html", "meta viewport уже есть, текст не менялся: %d байт UTF-8", htmlBytes.length);
        } else {
            j.f("html", "meta viewport добавлен (+%d символов): %d байт UTF-8", prepared.length() - html.length(),
                    htmlBytes.length);
        }
        long tHtml = j.elapsedMs();
        byte[] manifest = manifest(label, pkg, version, j);
        long tManifest = j.elapsedMs();
        j.f("манифест", "готов: %d байт, начало %s", manifest.length, Journal.hex(manifest, 16));
        int density = Math.max(1, Math.min(0xfffe, Math.round(iconPx * 160f / 48f)));
        j.f("иконка", "%dx%d px при 48 dp -> плотность ресурса %d dpi (система сама масштабирует под экран)",
                iconPx, iconPx, density);
        byte[] arsc = Arsc.build("res/i", density, j);
        long tArsc = j.elapsedMs();
        Zip zip = new Zip(j);
        zip.add("AndroidManifest.xml", manifest, false);
        zip.add("classes.dex", dex, false);
        zip.add("resources.arsc", arsc, true);
        zip.add("res/i", icon, false);
        zip.add("assets/index.html", htmlBytes, false);
        byte[] apk;
        try {
            apk = V2.sign(zip, signer, j);
        } catch (GeneralSecurityException e) {
            throw new BuildException("Не удалось подписать APK: " + e.getMessage(), e);
        }
        try {
            j.f("итог", "APK: %d байт (%.2f КиБ), SHA-256 %s", apk.length, apk.length / 1024.0, sha256(apk));
        } catch (GeneralSecurityException e) {
            throw new BuildException("SHA-256 недоступен: " + e.getMessage(), e);
        }
        j.f("итог", "состав: манифест %d, DEX %d, ресурсы %d, иконка %d, HTML %d, подпись+каталог %d",
                manifest.length, dex.length, arsc.length, icon.length, htmlBytes.length,
                apk.length - zip.body().length);
        j.f("итог", "доля иконки в APK: %.0f%%, доля HTML: %.0f%%, фиксированная часть (манифест, DEX, ресурсы, ZIP, подпись): %d байт",
                100.0 * icon.length / apk.length, 100.0 * htmlBytes.length / apk.length,
                apk.length - icon.length - htmlBytes.length);
        long tEnd = j.elapsedMs();
        j.f("итог", "время по этапам, мс: проверка %d, DEX %d, HTML %d, манифест %d, ресурсы %d, ZIP+подпись %d",
                tCheck, tDex - tCheck, tHtml - tDex, tManifest - tHtml, tArsc - tManifest, tEnd - tArsc);
        j.f("итог", "сборка завершена за %d мс", tEnd);
        return apk;
    }
}
