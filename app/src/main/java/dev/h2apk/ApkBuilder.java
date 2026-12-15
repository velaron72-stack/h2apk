package dev.h2apk;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.regex.Pattern;

final class ApkBuilder {
    static final int MIN_SDK = 24;
    static final int TARGET_SDK = 33;
    static final String ACTIVITY = "a.a";
    private static final Pattern PKG = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    private static final Pattern VER = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){0,2}");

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
        return Axml.build(root);
    }

    static byte[] build(String label, String pkg, String version, String html, byte[] icon, byte[] dex,
                        Signer signer) throws BuildException {
        label = label.trim();
        pkg = pkg.trim();
        version = version.trim();
        if (label.isEmpty()) {
            throw new BuildException("Введите название приложения");
        }
        checkPackage(pkg);
        if (html.trim().isEmpty()) {
            throw new BuildException("Вставьте HTML-код или импортируйте файл");
        }
        if (icon == null || icon.length == 0) {
            throw new BuildException("Не удалось подготовить иконку");
        }
        if (dex == null || dex.length < 0x70) {
            throw new BuildException("Повреждён шаблон DEX внутри конструктора");
        }
        byte[] manifest = manifest(label, pkg, version);
        Zip zip = new Zip();
        zip.add("AndroidManifest.xml", manifest, false);
        zip.add("classes.dex", dex, false);
        zip.add("resources.arsc", Arsc.build("res/i"), true);
        zip.add("res/i", icon, false);
        zip.add("assets/index.html", Html.prepare(html).getBytes(StandardCharsets.UTF_8), false);
        try {
            return V2.sign(zip, signer);
        } catch (GeneralSecurityException e) {
            throw new BuildException("Не удалось подписать APK: " + e.getMessage(), e);
        }
    }
}
