package com.controlbetico.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.PluginHandle;
import ee.forgr.capacitor.social.login.GoogleProvider;
import ee.forgr.capacitor.social.login.ModifiedMainActivityForSocialLoginPlugin;
import ee.forgr.capacitor.social.login.SocialLoginPlugin;
import java.io.File;
import java.io.IOException;

public class MainActivity extends BridgeActivity implements ModifiedMainActivityForSocialLoginPlugin {

    // WebView temporária usada para imprimir / gerar o PDF dos relatórios.
    private WebView printWebView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Ponte para o JavaScript imprimir e gerar PDF de verdade no Android
        // (window.print() não funciona dentro do WebView do app).
        getBridge().getWebView().addJavascriptInterface(new PrintBridge(), "CBPrint");
    }

    public class PrintBridge {

        /** Abre a tela de impressão do Android com o HTML do relatório. */
        @JavascriptInterface
        public void imprimirHtml(final String html, final String titulo) {
            runOnUiThread(() -> carregar(html, webView -> {
                PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                if (pm != null) {
                    pm.print(titulo, webView.createPrintDocumentAdapter(titulo), null);
                }
            }));
        }

        /** Gera o PDF do relatório na pasta de cache e avisa o JavaScript com o caminho. */
        @JavascriptInterface
        public void gerarPdfHtml(final String html, final String titulo, final String nomeArquivo) {
            runOnUiThread(() -> carregar(html, webView -> {
                final PrintDocumentAdapter adapter = webView.createPrintDocumentAdapter(titulo);
                final PrintAttributes attrs = new PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                        .setResolution(new PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build();
                adapter.onLayout(null, attrs, null, new PrintDocumentAdapter.LayoutResultCallback() {
                    @Override
                    public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
                        final File arquivo = new File(getCacheDir(), nomeArquivo);
                        try {
                            final ParcelFileDescriptor destino = ParcelFileDescriptor.open(
                                    arquivo,
                                    ParcelFileDescriptor.MODE_CREATE
                                            | ParcelFileDescriptor.MODE_WRITE_ONLY
                                            | ParcelFileDescriptor.MODE_TRUNCATE);
                            adapter.onWrite(new PageRange[]{PageRange.ALL_PAGES}, destino,
                                    new CancellationSignal(),
                                    new PrintDocumentAdapter.WriteResultCallback() {
                                        @Override
                                        public void onWriteFinished(PageRange[] pages) {
                                            try { destino.close(); } catch (IOException ignored) {}
                                            avisarPdfPronto(arquivo);
                                        }

                                        @Override
                                        public void onWriteFailed(CharSequence error) {
                                            try { destino.close(); } catch (IOException ignored) {}
                                            Log.e("ControlBetico", "Falha ao gerar PDF: " + error);
                                            avisarPdfPronto(null);
                                        }
                                    });
                        } catch (IOException e) {
                            Log.e("ControlBetico", "Falha ao gerar PDF", e);
                            avisarPdfPronto(null);
                        }
                    }

                    @Override
                    public void onLayoutFailed(CharSequence error) {
                        Log.e("ControlBetico", "Falha no layout do PDF: " + error);
                        avisarPdfPronto(null);
                    }
                }, null);
            }));
        }
    }

    private interface AoCarregar {
        void executar(WebView webView);
    }

    private void carregar(String html, AoCarregar aoCarregar) {
        printWebView = new WebView(this);
        printWebView.getSettings().setJavaScriptEnabled(true);
        printWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                aoCarregar.executar(view);
            }
        });
        printWebView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
    }

    private void avisarPdfPronto(File arquivo) {
        final String uri = arquivo == null ? "" : "file://" + arquivo.getAbsolutePath();
        runOnUiThread(() -> getBridge().getWebView().evaluateJavascript(
                "window.__cbPdfPronto && window.__cbPdfPronto('" + uri + "')", null));
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode >= GoogleProvider.REQUEST_AUTHORIZE_GOOGLE_MIN && requestCode < GoogleProvider.REQUEST_AUTHORIZE_GOOGLE_MAX) {
            PluginHandle handle = getBridge().getPlugin("SocialLogin");
            if (handle == null) {
                Log.i("ControlBetico", "SocialLogin plugin não encontrado");
                return;
            }
            com.getcapacitor.Plugin plugin = handle.getInstance();
            if (plugin instanceof SocialLoginPlugin) {
                ((SocialLoginPlugin) plugin).handleGoogleLoginIntent(requestCode, data);
            }
        }
    }

    @Override
    public void IHaveModifiedTheMainActivityForTheUseWithSocialLoginPlugin() {}
}
