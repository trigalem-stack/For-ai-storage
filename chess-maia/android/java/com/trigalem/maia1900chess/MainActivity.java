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
import android.webkit.WebViewClient;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Обёртка вокруг index.html из assets: весь движок Maia 1900 работает локально
 * в WebView, интернет не используется и разрешение INTERNET не запрашивается.
 */
public class MainActivity extends Activity {
    private WebView web;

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

        web.setWebViewClient(new WebViewClient());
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
        try {
            String html = readAsset("index.html");
            if (html != null && html.length() > 1000) {
                web.loadDataWithBaseURL("https://maia.local/", html, "text/html", "utf-8", null);
                return;
            }
        } catch (Throwable t) {
            // ниже — резервный путь
        }
        web.loadUrl("file:///android_asset/index.html");
    }

    private String readAsset(String name) throws Exception {
        InputStream in = getAssets().open(name);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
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
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }
}
