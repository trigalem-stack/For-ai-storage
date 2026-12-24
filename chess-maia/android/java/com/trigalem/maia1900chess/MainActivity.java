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
 * Обёртка вокруг index.html из assets: шахматы и движок Stockfish работают локально
 * в WebView, интернет не используется и разрешение INTERNET не запрашивается.
 */
public class MainActivity extends Activity {

    // Псевдо-домен приложения. Запрос к нему никогда не уходит в сеть:
    // его перехватывает shouldInterceptRequest и отдаёт index.html из assets.
    // Нужен нормальный origin (https), иначе WebView запрещает Blob-воркеры,
    // а на них держится запуск Stockfish.
    private static final String APP_ORIGIN = "https://maia.local/";
    private static final String APP_URL = APP_ORIGIN + "index.html";

    private WebView web;
    private volatile boolean pageReady = false;
    private volatile boolean fallbackTried = false;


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
            web.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void ready() { pageReady = true; }
            }, "AndroidBridge");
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
            // COOP/COEP: страница изолирована по origin, поэтому доступен
            // SharedArrayBuffer и многопоточный Stockfish (без этого — однопоточный)
            java.util.Map<String, String> h = new java.util.HashMap<String, String>();
            h.put("Access-Control-Allow-Origin", APP_ORIGIN);
            h.put("Cross-Origin-Opener-Policy", "same-origin");
            h.put("Cross-Origin-Embedder-Policy", "require-corp");
            h.put("Cross-Origin-Resource-Policy", "same-origin");
            if (path.isEmpty() || path.equals("index.html")) {
                InputStream in = getAssets().open("index.html");
                h.put("Cache-Control", "no-store");
                return new WebResourceResponse("text/html", "utf-8", 200, "OK", h, in);
            }
            // файлы движка: engines/<имя>.js / .wasm (только простые имена, без «..»)
            if (path.startsWith("engines/") && path.matches("engines/[a-z0-9._-]+\\.(js|wasm)")) {
                InputStream in = getAssets().open(path);
                String mime = path.endsWith(".wasm") ? "application/wasm" : "application/javascript";
                h.put("Cache-Control", "no-store");
                return new WebResourceResponse(mime, null, 200, "OK", h, in);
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
