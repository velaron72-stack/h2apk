package dev.h2apk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int RQ_ICON = 1;
    private static final int RQ_HTML = 2;
    private static final int RQ_PERM = 3;
    private static final int MAX_HTML = 16 * 1024 * 1024;
    private static final int INLINE_HTML = 200000;
    private static final String APK_MIME = "application/vnd.android.package-archive";

    private View gate;
    private View main;
    private View shown;
    private EditText nameEt;
    private EditText pkgEt;
    private EditText verEt;
    private EditText htmlEt;
    private ImageView iconView;
    private Button buildBtn;
    private TextView status;
    private Bitmap icon;
    private String pendingHtml;
    private boolean building;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        gate = buildGate();
        main = buildMain();
        if (!allowed()) {
            request();
        }
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private boolean allowed() {
        return getPackageManager().canRequestPackageInstalls();
    }

    private void request() {
        Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()));
        try {
            startActivityForResult(i, RQ_PERM);
        } catch (ActivityNotFoundException e) {
            fail("Не удалось открыть настройки. Выдайте разрешение на установку приложений вручную.");
        }
    }

    private void refresh() {
        View v = allowed() ? main : gate;
        if (v != shown) {
            shown = v;
            setContentView(v);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private View buildGate() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(24), dp(24), dp(24), dp(24));
        TextView t = new TextView(this);
        t.setText("Для работы нужно разрешение на установку приложений.\nБез него вход закрыт.");
        t.setTextSize(18);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        Button b = new Button(this);
        b.setText("Выдать разрешение");
        b.setOnClickListener(v -> request());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        l.addView(b, lp);
        return l;
    }

    private void add(LinearLayout col, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        col.addView(v, lp);
    }

    private EditText field(String hint, String text) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(text);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return e;
    }

    private View buildMain() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(16), dp(16), dp(16));
        sv.addView(col, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("HTML в APK");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);

        nameEt = field("Название приложения", "");
        pkgEt = field("Имя пакета", "com.example.app");
        verEt = field("Версия", "1.0");
        add(col, nameEt);
        add(col, pkgEt);
        add(col, verEt);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        iconView = new ImageView(this);
        iconView.setImageBitmap(Icons.fallback(""));
        row.addView(iconView, new LinearLayout.LayoutParams(dp(64), dp(64)));
        Button pick = new Button(this);
        pick.setText("Выбрать иконку");
        pick.setOnClickListener(v -> pickFile("image/*", RQ_ICON));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        plp.leftMargin = dp(12);
        row.addView(pick, plp);
        add(col, row);

        nameEt.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (icon == null) {
                    iconView.setImageBitmap(Icons.fallback(s.toString()));
                }
            }
        });

        htmlEt = new EditText(this);
        htmlEt.setHint("Вставьте HTML-код");
        htmlEt.setMinLines(8);
        htmlEt.setGravity(Gravity.TOP | Gravity.START);
        htmlEt.setTypeface(Typeface.MONOSPACE);
        htmlEt.setTextSize(12);
        htmlEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        add(col, htmlEt);

        Button imp = new Button(this);
        imp.setText("Импорт из файла");
        imp.setOnClickListener(v -> pickFile("*/*", RQ_HTML));
        add(col, imp);

        buildBtn = new Button(this);
        buildBtn.setText("Собрать");
        buildBtn.setOnClickListener(v -> build());
        add(col, buildBtn);

        status = new TextView(this);
        add(col, status);

        Button settings = new Button(this);
        settings.setText("Настройки: ключ подписи");
        settings.setOnClickListener(v -> showSettings());
        add(col, settings);
        return sv;
    }

    private File keyFile() {
        return new File(getFilesDir(), "k");
    }

    private String keyInfo() {
        try {
            Signer s = Keys.load(keyFile());
            if (s == null) {
                return "Ключ ещё не создан. Он создастся автоматически при первой сборке.";
            }
            return "Имя: " + s.name() + "\nSHA-256:\n" + s.fingerprint();
        } catch (GeneralSecurityException | IOException e) {
            return "Ключ повреждён и будет создан заново при следующей сборке.";
        }
    }

    private void showSettings() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(12), dp(20), 0);
        TextView info = new TextView(this);
        info.setTypeface(Typeface.MONOSPACE);
        info.setTextSize(12);
        info.setText(keyInfo());
        l.addView(info);
        EditText owner = field("Имя владельца нового ключа", "");
        add(l, owner);
        TextView warn = new TextView(this);
        warn.setText("Новый ключ заменит текущий: приложения, собранные прежним ключом, нельзя будет обновить поверх, их придётся удалить и установить заново.");
        warn.setTextSize(12);
        add(l, warn);
        new AlertDialog.Builder(this)
                .setTitle("Ключ подписи")
                .setView(l)
                .setPositiveButton("Создать новый", (d, w) -> createKey(owner.getText().toString()))
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void createKey(String name) {
        if (building) {
            fail("Дождитесь окончания сборки");
            return;
        }
        try {
            Signer s = Keys.create(keyFile(), name);
            status.setText("Новый ключ создан: " + s.name());
        } catch (BuildException e) {
            fail(e.getMessage());
        } catch (GeneralSecurityException | IOException e) {
            fail("Не удалось создать ключ: " + describe(e));
        }
    }

    private void pickFile(String type, int code) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(type);
        try {
            startActivityForResult(i, code);
        } catch (ActivityNotFoundException e) {
            fail("Не найден проводник для выбора файла");
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri u = data.getData();
        try {
            if (code == RQ_ICON) {
                icon = Icons.load(getContentResolver(), u);
                iconView.setImageBitmap(icon);
            } else if (code == RQ_HTML) {
                loadHtml(u);
            }
        } catch (IOException | RuntimeException e) {
            fail(describe(e));
        }
    }

    private void loadHtml(Uri u) throws IOException {
        byte[] raw;
        try (InputStream in = getContentResolver().openInputStream(u)) {
            if (in == null) {
                throw new IOException("Не удалось открыть файл");
            }
            raw = Io.readAll(in, MAX_HTML);
        }
        String s = new String(raw, StandardCharsets.UTF_8);
        if (s.startsWith("﻿")) {
            s = s.substring(1);
        }
        if (s.length() <= INLINE_HTML) {
            pendingHtml = null;
            htmlEt.setHint("Вставьте HTML-код");
            htmlEt.setText(s);
        } else {
            pendingHtml = s;
            htmlEt.setText("");
            htmlEt.setHint("Загружен файл: " + raw.length / 1024 + " КБ. Можно вставить другой код.");
        }
    }

    private void fail(String msg) {
        new AlertDialog.Builder(this).setTitle("Ошибка").setMessage(msg).setPositiveButton("OK", null).show();
    }

    private static String describe(Throwable t) {
        if (t instanceof OutOfMemoryError) {
            return "Недостаточно памяти";
        }
        String m = t.getMessage();
        return m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
    }

    private void build() {
        if (building) {
            return;
        }
        String typed = htmlEt.getText().toString();
        String html = typed.isEmpty() && pendingHtml != null ? pendingHtml : typed;
        String name = nameEt.getText().toString();
        String pkg = pkgEt.getText().toString();
        String ver = verEt.getText().toString();
        Bitmap ic = icon;
        building = true;
        buildBtn.setEnabled(false);
        status.setText("Сборка…");
        new Thread(() -> {
            String err = null;
            File out = null;
            try {
                out = doBuild(name, pkg, ver, html, ic);
            } catch (BuildException e) {
                err = e.getMessage();
            } catch (Throwable t) {
                err = "Сбой сборки: " + describe(t);
            }
            File f = out;
            String e = err;
            runOnUiThread(() -> done(f, e));
        }).start();
    }

    private void done(File f, String err) {
        building = false;
        buildBtn.setEnabled(true);
        if (err != null) {
            status.setText("");
            fail(err);
            return;
        }
        status.setText(String.format(Locale.ROOT, "Готово: %.1f КБ", f.length() / 1024.0));
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse("content://" + Prov.AUTHORITY + "/" + Prov.FILE), APK_MIME);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            fail("Системный установщик не найден");
        }
    }

    private File doBuild(String name, String pkg, String ver, String html, Bitmap ic) throws Exception {
        if (pkg.trim().equals(getPackageName())) {
            throw new BuildException("Это имя пакета занято самим конструктором, выберите другое");
        }
        byte[] iconBytes = Icons.encode(ic != null ? ic : Icons.fallback(name));
        byte[] dex;
        try (InputStream in = getAssets().open("t")) {
            dex = Io.readAll(in, 1 << 20);
        }
        byte[] apk = ApkBuilder.build(name, pkg, ver, html, iconBytes, dex, Keys.loadOrCreate(keyFile()));
        File f = new File(getCacheDir(), Prov.FILE);
        Io.write(f, apk);
        return f;
    }
}
