package com.controlbetico.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.pdf.PdfDocument;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.print.pdf.PrintedPdfDocument;
import android.view.View;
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
                // Os callbacks do PrintDocumentAdapter não são públicos, então o PDF
                // é desenhado página a página com o PrintedPdfDocument.
                final PrintAttributes attrs = new PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                        .setResolution(new PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build();
                final int largura = 794;   // A4 a 96 dpi
                final int alturaPagina = 1123;
                webView.measure(
                        View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                final int alturaTotal = Math.max(webView.getMeasuredHeight(), alturaPagina);
                webView.layout(0, 0, largura, alturaTotal);
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    final File arquivo = new File(getCacheDir(), nomeArquivo);
                    final PrintedPdfDocument documento = new PrintedPdfDocument(MainActivity.this, attrs);
                    try {
                        final int paginas = (int) Math.ceil((double) alturaTotal / alturaPagina);
                        for (int i = 0; i < paginas; i++) {
                            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(
                                    largura, alturaPagina, i)
                                    .setContentRect(new Rect(0, 0, largura, alturaPagina))
                                    .create();
                            PdfDocument.Page pagina = documento.startPage(info);
                            Canvas canvas = pagina.getCanvas();
                            canvas.save();
                            canvas.translate(0, -i * alturaPagina);
                            webView.draw(canvas);
                            canvas.restore();
                            documento.finishPage(pagina);
                        }
                        try (java.io.FileOutputStream saida = new java.io.FileOutputStream(arquivo)) {
                            documento.writeTo(saida);
                        }
                        avisarPdfPronto(arquivo);
                    } catch (Exception e) {
                        Log.e("ControlBetico", "Falha ao gerar PDF", e);
                        avisarPdfPronto(null);
                    } finally {
                        documento.close();
                    }
                }, 350);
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
        Log.i("ControlBetico", "CB_PDF " + (arquivo == null ? "falhou" : arquivo.length() + " bytes"));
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
