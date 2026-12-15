package dev.h2apk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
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
    private static final int PASTE_MIN = 400;
    private static final long MIN_RUN_MS = 1500;
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String LOG_TITLE = "Журнал сборки";
    private static final String LOG_HINT = "Здесь появится подробный журнал: проверка данных, DEX, манифест, ресурсы, ZIP и подпись.";

    private View gate;
    private View main;
    private View shown;
    private ScrollView scroll;
    private LinearLayout column;
    private Outlined nameF;
    private Outlined pkgF;
    private Outlined verF;
    private Outlined htmlF;
    private LinearLayout htmlSum;
    private TextView htmlInfo;
    private Button htmlExpand;
    private boolean pasted;
    private ImageView iconView;
    private Button buildBtn;
    private Button copyBtn;
    private Snake snake;
    private TextView logTitle;
    private TextView logView;
    private final StringBuilder logBuf = new StringBuilder();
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

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private View buildGate() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(32), dp(32), dp(32), dp(32));
        TextView t = Ui.text(this, "Нужно разрешение", 24, Ui.ON_SURFACE);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        TextView m = Ui.text(this, "Для установки собранных APK требуется разрешение на установку приложений. Пока оно не выдано, вход закрыт.", 14, Ui.VARIANT);
        m.setGravity(Gravity.CENTER);
        l.addView(m, Ui.wide(this, 12));
        Button b = Ui.button(this, "Выдать разрешение", Ui.PRIMARY, 2);
        b.setOnClickListener(v -> request());
        l.addView(b, Ui.lp(this, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 24));
        return l;
    }

    private View buildMain() {
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setClipChildren(false);
        column.setPadding(dp(20), dp(16), dp(20), dp(24));
        scroll.addView(column, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "HTML в APK", 28, Ui.ON_SURFACE);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button settings = Ui.button(this, "Настройки", Ui.PRIMARY, 1);
        settings.setOnClickListener(v -> showSettings());
        head.addView(settings);
        column.addView(head);
        column.addView(Ui.text(this, "Подписанный APK прямо на устройстве", 14, Ui.VARIANT), Ui.wide(this, 2));

        nameF = new Outlined(this, "Название приложения", false);
        pkgF = new Outlined(this, "Имя пакета", false);
        verF = new Outlined(this, "Версия", false);
        pkgF.setText("com.example.app");
        verF.setText("1.0");
        column.addView(nameF, Ui.wide(this, 28));
        column.addView(pkgF, Ui.wide(this, 20));
        column.addView(verF, Ui.wide(this, 20));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setBackground(Ui.outline(this, Ui.OUTLINE, 1, 12));
        iconView = new ImageView(this);
        iconView.setBackground(Ui.fill(this, Ui.SURFACE, 12));
        iconView.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        iconView.setClipToOutline(true);
        iconView.setImageBitmap(Icons.fallback(""));
        row.addView(iconView, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView it = Ui.text(this, "Иконка", 16, Ui.ON_SURFACE);
        LinearLayout.LayoutParams itp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        itp.leftMargin = dp(16);
        row.addView(it, itp);
        Button pick = Ui.button(this, "Выбрать", Ui.PRIMARY, 1);
        pick.setOnClickListener(v -> pickFile("image/*", RQ_ICON));
        row.addView(pick);
        column.addView(row, Ui.wide(this, 20));

        nameF.input().addTextChangedListener(new TextWatcher() {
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

        htmlF = new Outlined(this, "HTML-код", true);
        column.addView(htmlF, Ui.wide(this, 20));

        htmlSum = new LinearLayout(this);
        htmlSum.setOrientation(LinearLayout.VERTICAL);
        htmlSum.setPadding(dp(16), dp(12), dp(16), dp(12));
        htmlSum.setBackground(Ui.outline(this, Ui.OUTLINE, 1, 4));
        htmlSum.setFocusableInTouchMode(true);
        htmlSum.setVisibility(View.GONE);
        TextView sumTitle = Ui.text(this, "HTML-код · свёрнуто", 16, Ui.ON_SURFACE);
        htmlSum.addView(sumTitle);
        htmlInfo = Ui.text(this, "", 12, Ui.VARIANT);
        htmlInfo.setTypeface(Typeface.MONOSPACE);
        htmlSum.addView(htmlInfo, Ui.wide(this, 4));
        LinearLayout sumRow = new LinearLayout(this);
        sumRow.setOrientation(LinearLayout.HORIZONTAL);
        htmlExpand = Ui.button(this, "Развернуть", Ui.PRIMARY, 1);
        htmlExpand.setOnClickListener(v -> expandHtml());
        Button htmlClear = Ui.button(this, "Очистить", Ui.ERROR, 1);
        htmlClear.setOnClickListener(v -> clearHtml());
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        cp.leftMargin = dp(8);
        sumRow.addView(htmlExpand, ep);
        sumRow.addView(htmlClear, cp);
        htmlSum.addView(sumRow, Ui.wide(this, 8));
        column.addView(htmlSum, Ui.wide(this, 20));

        htmlF.input().addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (count - before >= PASTE_MIN) {
                    pasted = true;
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (pasted) {
                    pasted = false;
                    htmlF.post(() -> collapseHtml());
                }
            }
        });

        Button imp = Ui.button(this, "Импорт из файла", Ui.PRIMARY, 1);
        imp.setOnClickListener(v -> pickFile("*/*", RQ_HTML));
        column.addView(imp, Ui.wide(this, 12));

        buildBtn = Ui.button(this, "Собрать", Ui.PRIMARY, 2);
        buildBtn.setOnClickListener(v -> build());
        column.addView(buildBtn, Ui.lp(this, ViewGroup.LayoutParams.MATCH_PARENT, dp(56), 20));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(16));
        panel.setBackground(Ui.outline(this, Ui.OUTLINE, 1, 12));
        LinearLayout ph = new LinearLayout(this);
        ph.setOrientation(LinearLayout.HORIZONTAL);
        ph.setGravity(Gravity.CENTER_VERTICAL);
        logTitle = Ui.text(this, LOG_TITLE, 16, Ui.ON_SURFACE);
        ph.addView(logTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        copyBtn = Ui.button(this, "Копировать", Ui.PRIMARY, 1);
        copyBtn.setOnClickListener(v -> copyLog());
        ph.addView(copyBtn);
        panel.addView(ph);
        snake = new Snake(this);
        panel.addView(snake, Ui.wide(this, 4));
        logView = Ui.text(this, LOG_HINT, 11, Ui.VARIANT);
        logView.setTypeface(Typeface.MONOSPACE);
        panel.addView(logView, Ui.wide(this, 8));
        column.addView(panel, Ui.wide(this, 20));
        return scroll;
    }

    private void collapseHtml() {
        String typed = htmlF.text();
        String s = typed.isEmpty() && pendingHtml != null ? pendingHtml : typed;
        if (s.isEmpty()) {
            return;
        }
        int lines = 1;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\n') {
                lines++;
            }
        }
        htmlInfo.setText(String.format(Locale.ROOT, "%d строк · %d символов · %.1f КБ\n%s", lines, s.length(),
                s.length() / 1024.0, Journal.clip(s.trim(), 60)));
        htmlExpand.setVisibility(typed.isEmpty() ? View.GONE : View.VISIBLE);
        htmlSum.setVisibility(View.VISIBLE);
        htmlSum.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(htmlF.input().getWindowToken(), 0);
        }
        htmlF.setVisibility(View.GONE);
    }

    private void expandHtml() {
        htmlSum.setVisibility(View.GONE);
        htmlF.setVisibility(View.VISIBLE);
        htmlF.input().requestFocus();
    }

    private void clearHtml() {
        pendingHtml = null;
        htmlF.setLabel("HTML-код");
        htmlF.setText("");
        htmlSum.setVisibility(View.GONE);
        htmlF.setVisibility(View.VISIBLE);
    }

    private void copyLog() {
        if (logBuf.length() == 0) {
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("h2apk", logBuf.toString()));
        copyBtn.setText("Скопировано");
        copyBtn.postDelayed(() -> copyBtn.setText("Копировать"), 1500);
    }

    private void appendLog(String line) {
        logBuf.append(line).append('\n');
        logView.append(line + "\n");
        scroll.post(() -> scroll.scrollTo(0, column.getBottom()));
    }

    private void resetLog() {
        logBuf.setLength(0);
        logView.setText("");
        logView.setTextColor(Ui.ON_SURFACE);
    }

    private int iconLevel() {
        int v = getSharedPreferences("s", MODE_PRIVATE).getInt("ib", 0);
        return v < 0 || v >= IconFit.NAMES.length ? 0 : v;
    }

    private void styleLevels(Button[] bs, int sel) {
        for (int i = 0; i < bs.length; i++) {
            if (i == sel) {
                Ui.skin(this, bs[i], Ui.PRIMARY, 2, 0x1F6750A4);
            } else {
                Ui.skin(this, bs[i], Ui.VARIANT, 1, 0);
            }
        }
    }

    private View levelRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        final Button[] bs = new Button[IconFit.NAMES.length];
        for (int i = 0; i < bs.length; i++) {
            final int k = i;
            bs[i] = Ui.button(this, IconFit.NAMES[i], Ui.PRIMARY, 1);
            bs[i].setTextSize(12);
            bs[i].setPadding(dp(8), 0, dp(8), 0);
            bs[i].setOnClickListener(v -> {
                getSharedPreferences("s", MODE_PRIVATE).edit().putInt("ib", k).apply();
                styleLevels(bs, k);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) {
                p.leftMargin = dp(8);
            }
            r.addView(bs[i], p);
        }
        styleLevels(bs, iconLevel());
        return r;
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

    private AlertDialog show(AlertDialog.Builder b) {
        AlertDialog d = b.create();
        d.show();
        d.getWindow().setBackgroundDrawable(Ui.fill(this, Ui.SURFACE, 28));
        return d;
    }

    private void showSettings() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setClipChildren(false);
        l.setPadding(dp(24), dp(8), dp(24), 0);
        l.addView(Ui.text(this, "Размер иконки в APK", 14, Ui.ON_SURFACE));
        l.addView(levelRow(), Ui.wide(this, 8));
        l.addView(Ui.text(this, "Минимум: до 2 КБ, Баланс: до 4 КБ, Качество: 144 px без ограничения. Чем меньше иконка, тем легче готовый APK.", 12, Ui.VARIANT), Ui.wide(this, 8));
        l.addView(Ui.text(this, "Ключ подписи", 14, Ui.ON_SURFACE), Ui.wide(this, 24));
        TextView info = Ui.text(this, keyInfo(), 12, Ui.ON_SURFACE);
        info.setTypeface(Typeface.MONOSPACE);
        l.addView(info, Ui.wide(this, 8));
        Outlined owner = new Outlined(this, "Имя владельца нового ключа", false);
        l.addView(owner, Ui.wide(this, 20));
        l.addView(Ui.text(this, "Новый ключ заменит текущий: приложения, собранные прежним ключом, нельзя будет обновить поверх, их придётся удалить и установить заново.", 12, Ui.VARIANT), Ui.wide(this, 12));
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        show(new AlertDialog.Builder(this)
                .setTitle("Настройки")
                .setView(sv)
                .setPositiveButton("Создать новый ключ", (d, w) -> createKey(owner.text()))
                .setNegativeButton("Закрыть", null));
    }

    private void createKey(String name) {
        if (building) {
            fail("Дождитесь окончания сборки");
            return;
        }
        try {
            Signer s = Keys.create(keyFile(), name);
            logTitle.setText(LOG_TITLE + " · новый ключ: " + s.name());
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
            htmlF.setLabel("HTML-код");
            htmlF.setText(s);
        } else {
            pendingHtml = s;
            htmlF.setText("");
            htmlF.setLabel("HTML-код · загружен файл " + raw.length / 1024 + " КБ");
        }
        collapseHtml();
    }

    private void fail(String msg) {
        show(new AlertDialog.Builder(this).setTitle("Ошибка").setMessage(msg).setPositiveButton("OK", null));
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
        String typed = htmlF.text();
        String html = typed.isEmpty() && pendingHtml != null ? pendingHtml : typed;
        String name = nameF.text();
        String pkg = pkgF.text();
        String ver = verF.text();
        Bitmap ic = icon;
        building = true;
        buildBtn.setEnabled(false);
        buildBtn.setAlpha(0.4f);
        resetLog();
        logTitle.setText(LOG_TITLE + " · идёт сборка");
        snake.setState(Snake.RUN);
        Journal j = new Journal(line -> runOnUiThread(() -> appendLog(line)));
        j.f("вход", "источник HTML: %s", typed.isEmpty() && pendingHtml != null ? "импортированный файл" : "поле ввода");
        new Thread(() -> {
            String err = null;
            File out = null;
            try {
                out = doBuild(name, pkg, ver, html, ic, j);
                long left = MIN_RUN_MS - j.elapsedMs();
                if (left > 0) {
                    try {
                        Thread.sleep(left);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            } catch (BuildException e) {
                err = e.getMessage();
                j.d("ошибка", err);
                if (e.getCause() != null) {
                    j.d("ошибка", Journal.trace(e, 6));
                }
            } catch (Throwable t) {
                err = "Сбой сборки: " + describe(t);
                j.d("ошибка", err);
                j.d("ошибка", Journal.trace(t, 8));
            }
            File f = out;
            String e = err;
            runOnUiThread(() -> done(f, e, j));
        }).start();
    }

    private void done(File f, String err, Journal j) {
        building = false;
        buildBtn.setEnabled(true);
        buildBtn.setAlpha(1f);
        if (err != null) {
            snake.setState(Snake.FAIL);
            logTitle.setText(LOG_TITLE + " · ошибка");
            logView.setTextColor(Ui.ERROR);
            fail(err);
            return;
        }
        snake.setState(Snake.DONE);
        logTitle.setText(String.format(Locale.ROOT, "%s · готово, %.1f КБ", LOG_TITLE, f.length() / 1024.0));
        j.f("установка", "content://%s/%s, тип %s, право чтения выдаётся установщику", Prov.AUTHORITY, Prov.FILE, APK_MIME);
        j.d("установка", "открываю системный установщик…");
        snake.postDelayed(() -> install(), 700);
    }

    private void install() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse("content://" + Prov.AUTHORITY + "/" + Prov.FILE), APK_MIME);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            fail("Системный установщик не найден");
        }
    }

    private File doBuild(String name, String pkg, String ver, String html, Bitmap ic, Journal j) throws Exception {
        if (pkg.trim().equals(getPackageName())) {
            throw new BuildException("Это имя пакета занято самим конструктором, выберите другое");
        }
        j.f("старт", "сборка начата, Android API %d", android.os.Build.VERSION.SDK_INT);
        j.f("система", "%s %s, Android %s, ABI %s", android.os.Build.MANUFACTURER, android.os.Build.MODEL,
                android.os.Build.VERSION.RELEASE,
                android.os.Build.SUPPORTED_ABIS.length > 0 ? android.os.Build.SUPPORTED_ABIS[0] : "?");
        Runtime rt = Runtime.getRuntime();
        j.f("память", "куча: занято %d МБ из %d МБ, максимум %d МБ, процессоров %d",
                (rt.totalMemory() - rt.freeMemory()) >> 20, rt.totalMemory() >> 20, rt.maxMemory() >> 20,
                rt.availableProcessors());
        j.f("вход", "исходный HTML: %d символов", html.length());
        j.d("иконка", ic != null ? "источник: выбранный файл, 144×144" : "источник: сгенерирована из первой буквы названия, 144×144");
        int level = iconLevel();
        j.f("иконка", "режим сжатия: %s (%s)", IconFit.NAMES[level], IconFit.budgetText(level));
        IconFit.Result ir = Icons.fit(ic != null ? ic : Icons.fallback(name), IconFit.BUDGET[level], j);
        j.f("иконка", "выбрано: WebP %dx%d px, качество %d, %d байт", ir.size, ir.size, ir.quality, ir.data.length);
        byte[] dex;
        try (InputStream in = getAssets().open("t")) {
            dex = Io.readAll(in, 1 << 20);
        }
        j.f("шаблон", "DEX-шаблон прочитан из assets/t: %d байт", dex.length);
        File kf = keyFile();
        boolean had = kf.isFile();
        Signer sg = Keys.loadOrCreate(kf);
        j.f("ключ", "%s: %s, SHA-256 %s", had ? "используется сохранённый ключ" : "создан новый ключ (первая сборка)",
                sg.name(), sg.fingerprint());
        byte[] apk = ApkBuilder.build(name, pkg, ver, html, ir.data, ir.size, dex, sg, j);
        File f = new File(getCacheDir(), Prov.FILE);
        Io.write(f, apk);
        j.f("файл", "записан %s, %d байт, путь %s", f.getName(), f.length(), f.getParent());
        j.f("память", "куча после сборки: занято %d МБ", (rt.totalMemory() - rt.freeMemory()) >> 20);
        return f;
    }
}
