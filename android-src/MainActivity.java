package com.controlbetico.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.util.Base64;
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
            runOnUiThread(() -> carregar(html, false, webView -> {
                PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                if (pm != null) {
                    pm.print(titulo, webView.createPrintDocumentAdapter(titulo), null);
                }
            }));
        }

        /** Gera o PDF do relatório na pasta de cache e avisa o JavaScript com o caminho. */
        @JavascriptInterface
        public void gerarPdfHtml(final String html, final String titulo, final String nomeArquivo) {
            runOnUiThread(() -> carregar(html, true, webView -> {
                // Os callbacks do PrintDocumentAdapter não são públicos, então o PDF
                // é desenhado página a página com o PrintedPdfDocument.
                final PrintAttributes attrs = new PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                        .setResolution(new PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build();
                // A página do PDF é em pontos (A4 = 595x842) e a WebView em pixels:
                // sem escalar, o conteúdo sai gigante e cortado. Com margem de 36pt,
                // igual ao modo imprimir.
                final float densidade = getResources().getDisplayMetrics().density;
                final int largura = Math.round(794 * densidade);  // 794px CSS em pixels do aparelho
                final float margem = 36f;              // pt
                final float escala = (595f - 2 * margem) / largura;
                final int alturaPagina = (int) ((842f - 2 * margem) / escala);  // px por página
                webView.measure(
                        View.MeasureSpec.makeMeasureSpec(largura, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                webView.layout(0, 0, largura, Math.max(webView.getMeasuredHeight(), alturaPagina));
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    final int alturaConteudo = (int) Math.ceil(webView.getContentHeight() * webView.getScale());
                    final int alturaTotal = Math.max(alturaConteudo, alturaPagina);
                    if (webView.getHeight() != alturaTotal) webView.layout(0, 0, largura, alturaTotal);
                    // Escolhe onde cada página termina sem cortar linhas de tabela, cartões ou gráficos:
                    // o JavaScript da página procura, perto do fim de cada página, um ponto entre dois blocos.
                    final float px = webView.getScale(); // pixels do aparelho por pixel CSS
                    final int hCss = (int) Math.floor(alturaPagina / px);
                    final String js = "(function(H){var sel='tr,thead,.kpi,.cel,.card>*,.card,svg,li,.leg,h1,h2,h3,p,.row,.dest,.tir,header,footer,.foot';"
                            + "var R=[];document.querySelectorAll(sel).forEach(function(e){var r=e.getBoundingClientRect();if(r.height>2&&r.height<(e.tagName==='TR'?H*0.35:H*0.92))R.push([r.top+window.scrollY,r.bottom+window.scrollY]);});"
                            + "var T=Math.max(document.documentElement.scrollHeight,document.body.scrollHeight);"
                            + "function ok(y){for(var i=0;i<R.length;i++){if(R[i][0]<y-1&&R[i][1]>y+1)return false;}return true;}"
                            + "var c=[0],y=0;while(y+H<T){var lim=y+H,b=-1,k=R.map(function(r){return r[1];}).filter(function(v){return v>y+H*0.45&&v<=lim;}).sort(function(a,b){return b-a;});"
                            + "for(var j=0;j<k.length;j++){if(ok(k[j])){b=k[j];break;}}if(b<0)b=lim;c.push(b);y=b;}c.push(T);return c;})(" + hCss + ")";
                    webView.evaluateJavascript(js, valor -> {
                        java.util.ArrayList<Integer> cortes = new java.util.ArrayList<>();
                        try {
                            org.json.JSONArray a = new org.json.JSONArray(valor);
                            for (int k = 0; k < a.length(); k++) cortes.add((int) Math.round(a.getDouble(k) * px));
                        } catch (Exception e) {
                            Log.w("ControlBetico", "Quebras de página: usando corte fixo", e);
                        }
                        if (cortes.size() < 2) {
                            cortes.clear();
                            for (int y = 0; y < alturaTotal; y += alturaPagina) cortes.add(y);
                            cortes.add(alturaTotal);
                        }
                        cortes.set(cortes.size() - 1, Math.max(cortes.get(cortes.size() - 1), Math.min(alturaTotal, cortes.get(cortes.size() - 1))));
                        final int paginas = cortes.size() - 1;
                        final File arquivo = new File(getCacheDir(), nomeArquivo);
                        final PrintedPdfDocument documento = new PrintedPdfDocument(MainActivity.this, attrs);
                        try {
                            for (int i = 0; i < paginas; i++) {
                                final int inicio = cortes.get(i), fim = Math.min(cortes.get(i + 1), inicio + alturaPagina);
                                if (fim <= inicio) continue;
                                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(595, 842, i)
                                        .setContentRect(new Rect(0, 0, 595, 842))
                                        .create();
                                PdfDocument.Page pagina = documento.startPage(info);
                                Canvas canvas = pagina.getCanvas();
                                canvas.drawColor(Color.WHITE);
                                canvas.save();
                                canvas.translate(margem, margem);
                                canvas.scale(escala, escala);
                                // recorta: nada do relatório invade a margem de cima/baixo
                                canvas.clipRect(0, 0, largura, fim - inicio);
                                canvas.translate(0, -inicio);
                                webView.draw(canvas);
                                canvas.restore();
                                documento.finishPage(pagina);
                            }
                            try (java.io.FileOutputStream saida = new java.io.FileOutputStream(arquivo)) {
                                documento.writeTo(saida);
                            }
                            avisarPdfPronto(arquivo, paginas);
                        } catch (Exception e) {
                            Log.e("ControlBetico", "Falha ao gerar PDF", e);
                            avisarPdfPronto(null, 0);
                        } finally {
                            documento.close();
                        }
                    });
                }, 500);
            }));
        }

        /** Desenha a 1ª página do PDF gerado e devolve a imagem (autoteste visual). */
        @JavascriptInterface
        public void renderizarPrimeiraPagina(final String nomeArquivo) {
            new Thread(() -> {
                String b64 = "";
                try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(
                        new File(getCacheDir(), nomeArquivo), ParcelFileDescriptor.MODE_READ_ONLY);
                     PdfRenderer renderer = new PdfRenderer(fd)) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < Math.min(2, renderer.getPageCount()); i++) {
                        PdfRenderer.Page pagina = renderer.openPage(i);
                        Bitmap bmp = Bitmap.createBitmap(446, 631, Bitmap.Config.ARGB_8888);
                        bmp.eraseColor(Color.WHITE);
                        pagina.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        pagina.close();
                        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
                        if (sb.length() > 0) sb.append('|');
                        sb.append(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP));
                    }
                    b64 = sb.toString();
                } catch (Exception e) {
                    Log.e("ControlBetico", "Falha ao renderizar PDF", e);
                }
                final String resultado = b64;
                runOnUiThread(() -> getBridge().getWebView().evaluateJavascript(
                        "window.__cbPdfImagem && window.__cbPdfImagem('" + resultado + "')", null));
            }).start();
        }
    }

    private interface AoCarregar {
        void executar(WebView webView);
    }

    private void carregar(String html, boolean larguraDePagina, AoCarregar aoCarregar) {
        if (larguraDePagina) WebView.enableSlowWholeDocumentDraw();
        printWebView = new WebView(this);
        printWebView.getSettings().setJavaScriptEnabled(true);
        if (larguraDePagina) {
            // Sem isto a WebView ignora a largura de página do relatório e
            // desenha com layout estreito de celular, gigante no PDF.
            printWebView.getSettings().setUseWideViewPort(true);
            printWebView.getSettings().setLoadWithOverviewMode(true);
            printWebView.getSettings().setTextZoom(100);
        }
        printWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                aoCarregar.executar(view);
            }
        });
        printWebView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
    }

    private void avisarPdfPronto(File arquivo, int paginas) {
        final String uri = arquivo == null ? "" : "file://" + arquivo.getAbsolutePath() + "#paginas=" + paginas;
        Log.i("ControlBetico", "CB_PDF " + (arquivo == null ? "falhou" : arquivo.length() + " bytes, " + paginas + " paginas"));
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
