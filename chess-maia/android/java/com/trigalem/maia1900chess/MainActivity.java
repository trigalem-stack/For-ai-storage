package com.trigalem.maia1900chess;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;

/**
 * Обёртка вокруг index.html из assets: весь движок Maia 1900 работает локально
 * в WebView, интернет не используется и разрешение INTERNET не запрашивается.
 */
public class MainActivity extends Activity {

    // ---------- нативная Maia 1900 (Rust + JNI-прослойка) ----------
    private static native int maiaLoad(byte[] data);
    private static native int maiaReady();
    private static native String maiaEval(String planes, int topK);
    private static native String[] maiaEvalBatch(String joined, int count);
    private static boolean maiaLib = false;
    static {
        try { System.loadLibrary("maia"); maiaLib = true; } catch (Throwable t) { maiaLib = false; }
    }

    /** Читает веса из assets и отдаёт их нативной части. */
    private boolean ensureMaia() {
        if (!maiaLib) return false;
        if (maiaReady() > 0) return true;
        try {
            java.io.InputStream in = getAssets().open("maia1900.bin");
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            in.close();
            return maiaLoad(bo.toByteArray()) > 0;
        } catch (Throwable t) { return false; }
    }
    // Псевдо-домен приложения. Запрос к нему никогда не уходит в сеть:
    // его перехватывает shouldInterceptRequest и отдаёт index.html из assets.
    // Нужен нормальный origin (https), иначе WebView запрещает Blob-воркеры,
    // а на них держится запуск Stockfish и сети Maia.
    private static final String APP_ORIGIN = "https://maia.local/";
    private static final String APP_URL = APP_ORIGIN + "index.html";

    private WebView web;
    private volatile boolean pageReady = false;
    private volatile boolean fallbackTried = false;

    // Нативный движок: отдельный процесс, собранный под arm64 (см.
    // .github/workflows/native-engine.yml). Лежит в lib/arm64-v8a/libstockfish.so,
    // система распаковывает его при установке, и оттуда его можно запускать.
    // Именно он умеет настоящие потоки: страница просит Threads 4.
    private Process sfProc = null;
    private final StringBuilder sfOut = new StringBuilder();
    private final StringBuilder sfErr = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(0xFF14161C);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        WebView.setWebContentsDebuggingEnabled(false);

        try {
            ensureMaia();
            web.addJavascriptInterface(new Object() {
                @android.webkit.JavascriptInterface
                public int ready() { return ensureMaia() && maiaReady() > 0 ? 1 : 0; }
                @android.webkit.JavascriptInterface
                public String[] evalBatch(String joined) {
                    if (!ensureMaia()) return null;
                    try { return maiaEvalBatch(joined, 4); } catch (Throwable t) { return null; }
                }
                @android.webkit.JavascriptInterface
                public String eval(String planes) {
                    if (!ensureMaia()) return null;
                    try { return maiaEval(planes, 64); } catch (Throwable t) { return null; }
                }
            }, "NativeMaia");
            web.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void ready() { pageReady = true; }
            }, "AndroidBridge");
        } catch (Throwable ignored) { }

        startNativeEngine();
        try {
            web.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public boolean ready() { return sfProc != null; }

                @JavascriptInterface
                public void send(String cmd) {
                    try {
                        if (sfProc == null) return;
                        sfProc.getOutputStream().write((cmd + "\n").getBytes("UTF-8"));
                        sfProc.getOutputStream().flush();
                    } catch (Throwable ignored) { }
                }

                @JavascriptInterface
                public String read() {
                    synchronized (sfOut) {
                        String s = sfOut.toString();
                        sfOut.setLength(0);
                        return s;
                    }
                }
            }, "NativeSF");
        } catch (Throwable ignored) { }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                return localResponse(url);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, android.webkit.WebResourceRequest req) {
                return localResponse(req.getUrl() != null ? req.getUrl().toString() : null);
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        // долгое нажатие не должно вызывать выделение текста и мешать перетаскиванию фигур
        web.setLongClickable(false);
        web.setHapticFeedbackEnabled(false);
        web.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                return true;
            }
        });
        loadApp();
        setContentView(web);
    }

    /**
     * Отдаём страницу приложения из assets по адресу https://maia.local/index.html.
     * Всё содержимое лежит внутри index.html, поэтому других запросов нет;
     * на всё остальное — пустой ответ 404 (в сеть ничего не уходит, разрешения
     * INTERNET у приложения нет).
     */
    private WebResourceResponse localResponse(String url) {
        if (url == null) return null;
        if (!url.startsWith("https://maia.local/")) return null;
        try {
            String path = url.substring(APP_ORIGIN.length());
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            if (path.isEmpty() || path.equals("index.html")) {
                InputStream in = getAssets().open("index.html");
                java.util.Map<String, String> h = new java.util.HashMap<String, String>();
                h.put("Access-Control-Allow-Origin", APP_ORIGIN);
                h.put("Cache-Control", "no-store");
                return new WebResourceResponse("text/html", "utf-8", 200, "OK", h, in);
            }
        } catch (Throwable ignored) { }
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
            new java.util.HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    /**
     * Страница из assets грузится с HTTPS-origin.
     *
     * Это не косметика: у страницы, открытой как file:///android_asset/..., origin
     * равен «null», и WebView в этом случае запрещает Blob-воркеры. А Stockfish
     * (3 МБ asm.js) запускается именно так — из Blob в отдельном потоке. На
     * file:// движок молча не стартовал, и разметка ходов считалась по грубой
     * статической оценке: отсюда и «почти всё теория/лучший», и подсказка без
     * проверки тактики.
     *
     * С base URL https://maia.local/ origin нормальный: Blob-воркеры работают,
     * localStorage тоже. Сети при этом нет — всё содержимое страницы внутри неё.
     */
    /**
     * Запускает нативный Stockfish отдельным процессом. Он в 20–40 раз быстрее
     * asm.js-версии и, главное, умеет несколько потоков (Threads=4), поэтому
     * ход продумывается быстрее и глубже.
     */
    private void startNativeEngine() {
        try {
            File bin = new File(getApplicationInfo().nativeLibraryDir, "libstockfish.so");
            if (!bin.exists()) return;
            ProcessBuilder pb = new ProcessBuilder(bin.getAbsolutePath());
            pb.redirectErrorStream(false);
            sfProc = pb.start();
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        java.io.BufferedReader r = new java.io.BufferedReader(
                            new java.io.InputStreamReader(sfProc.getInputStream(), "UTF-8"));
                        String line;
                        while ((line = r.readLine()) != null) {
                            synchronized (sfOut) { sfOut.append(line).append('\n'); }
                        }
                    } catch (Throwable ignored) { }
                }
            });
            t.setDaemon(true);
            t.start();
        } catch (Throwable t) {
            sfProc = null;
        }
    }

    private void loadApp() {
        pageReady = false;
        web.loadUrl(APP_URL);
        // страховка: если страница почему-то не поднялась (старый WebView,
        // не сработал перехват), грузим обычный file:// — движок тогда
        // считает прямо в странице, без воркеров, и всё равно работает
        web.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!pageReady && !fallbackTried) {
                    fallbackTried = true;
                    web.loadUrl("file:///android_asset/index.html");
                }
            }
        }, 9000);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && web != null) {
            // в приложении «назад» отменяет последний ход
            web.evaluateJavascript(
                "(function(){try{return (window.onAndroidBack&&window.onAndroidBack())?'1':'0';}catch(e){return '0';}})()",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        if (!"\"1\"".equals(value)) finish();
                    }
                });
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { if (sfProc != null) { sfProc.destroy(); } } catch (Throwable ignored) { }
        sfProc = null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        // сворачивание/уход из приложения: сначала сохраняем партию, потом пауза
        if (web != null) {
            try {
                web.evaluateJavascript(
                    "(function(){try{if(window.__app&&window.__app.flush)window.__app.flush();}catch(e){}})()", null);
            } catch (Throwable ignored) { }
            web.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }
}
