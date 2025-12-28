package com.fenix.odooexplorer;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebRequestError;

import java.io.File;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "OdooExplorer";
    private static final String TAG_NET = "Odoo_Net";

    // URL PRODUCCIÓN
    private static final String ODOO_URL = "http://192.168.101.14:8070";

    private static GeckoRuntime sRuntime;
    private GeckoSession mSession;
    private ProgressBar progressBar;
    private GeckoView geckoView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Log.i(TAG, "--- INICIANDO DIAGNÓSTICO ODOO 19 ---");

        // --- HARDWARE & KIOSK ---
        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED |
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED |
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );

        hideSystemUI();
        setContentView(R.layout.activity_main);

        geckoView = findViewById(R.id.geckoview);
        progressBar = findViewById(R.id.progressBar);

        // 1. INICIALIZACIÓN DEL RUNTIME
        if (sRuntime == null) {
            Log.d(TAG, "🔧 Creando nuevo GeckoRuntime...");
            sRuntime = createStableRuntime();
        }

        // 2. CONFIGURACIÓN DE SESIÓN
        GeckoSessionSettings sessionSettings = new GeckoSessionSettings.Builder()
                .usePrivateMode(false)
                .userAgentOverride("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:115.0) Gecko/20100101 Firefox/115.0")
                .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP)
                .build();

        mSession = new GeckoSession(sessionSettings);

        // 3. ASIGNACIÓN DE DELEGADOS (LOGS)
        setupNavigationDelegate();
        setupContentDelegate();
        setupProgressDelegate();

        // Vinculamos y cargamos
        mSession.open(sRuntime);
        geckoView.setSession(mSession);

        Log.i(TAG, "🚀 Cargando URI: " + ODOO_URL);
        mSession.loadUri(ODOO_URL);
    }

    private GeckoRuntime createStableRuntime() {
        File profileDir = new File(getFilesDir(), "stable_profile");
        File cacheDir = new File(getCacheDir(), "stable_cache");

        if (!profileDir.exists()) profileDir.mkdirs();
        if (!cacheDir.exists()) cacheDir.mkdirs();

        GeckoRuntimeSettings.Builder builder = new GeckoRuntimeSettings.Builder()
                .javaScriptEnabled(true)
                .consoleOutput(true); // CRÍTICO: Envía console.log de JS al Logcat (TAG: GeckoConsole)

        builder.arguments(new String[]{
                "--profile", profileDir.getAbsolutePath(),
                "--disk-cache-dir=" + cacheDir.getAbsolutePath(),
                "--disk-cache-size=314572800", // 300MB

                // --- OPTIMIZACIONES RK3288 ---
                "--user-pref", "layers.acceleration.force-enabled=true",
                "--user-pref", "gfx.webrender.all=true",
                "--user-pref", "dom.ipc.processCount=1", // Ahorro de RAM

                // --- PERSISTENCIA POS ---
                "--user-pref", "dom.storage.enabled=true",
                "--user-pref", "dom.indexedDB.enabled=true",
                "--user-pref", "dom.serviceWorkers.enabled=true",

                // --- SEGURIDAD ---
                "--user-pref", "security.mixed_content.block_active_content=false"
        });

        return GeckoRuntime.create(this, builder.build());
    }

    /**
     * Captura errores de red (WiFi inestable, caídas de servidor Odoo)
     */
    private void setupNavigationDelegate() {
        mSession.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Nullable
            @Override
            public GeckoResult<String> onLoadError(@NonNull GeckoSession session, @Nullable String uri, @NonNull WebRequestError error) {
                // Acceso directo a campos para evitar error 'cannot find symbol getCategory'
                int cat = error.category;
                int code = error.code;

                Log.e(TAG_NET, "❌ ERROR DE RED DETECTADO:");
                Log.e(TAG_NET, "📍 URI: " + uri);
                Log.e(TAG_NET, "📂 Categoría: " + cat + " | Código: " + code);

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this, "Error de Red ["+cat+":"+code+"]", Toast.LENGTH_LONG).show();
                    }
                });
                return GeckoResult.fromValue(null);
            }
        });
    }

    /**
     * Captura si la tablet se queda sin RAM (Content Process Crash)
     */
    private void setupContentDelegate() {
        mSession.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onCrash(@NonNull GeckoSession session) {
                Log.e(TAG, "☠️ CRASH DEL PROCESO DE CONTENIDO (Posible falta de RAM)");
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this, "Odoo colapsó. Recargando...", Toast.LENGTH_LONG).show();
                    }
                });
                mSession.reload();
            }
        });
    }

    private void setupProgressDelegate() {
        mSession.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(@NonNull GeckoSession session, @NonNull String url) {
                Log.d(TAG, "⏳ Iniciando carga: " + url);
                if (progressBar != null) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(0);
                }
            }

            @Override
            public void onPageStop(@NonNull GeckoSession session, boolean success) {
                Log.i(TAG, "🏁 Carga finalizada. Éxito: " + success);
                if (progressBar != null) {
                    progressBar.setVisibility(View.GONE);
                }
            }

            @Override
            public void onProgressChange(@NonNull GeckoSession session, int progress) {
                if (progressBar != null) progressBar.setProgress(progress);
            }
        });
    }

    private void hideSystemUI() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    @Override
    public void onBackPressed() { /* Bloqueado para Kiosk */ }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUI();
    }

    @Override
    protected void onDestroy() {
        Log.w(TAG, "🔻 Cerrando Actividad - Liberando sesión");
        if (mSession != null && mSession.isOpen()) {
            mSession.close();
        }
        super.onDestroy();
    }
}