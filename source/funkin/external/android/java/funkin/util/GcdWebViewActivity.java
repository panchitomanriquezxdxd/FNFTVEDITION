package funkin.util;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.URLDecoder;

import org.haxe.extension.Extension;

/**
 * Pantalla completa con WebView para abrir SliceGCD (Chart Editor GCD), pensada para TV / TV Box.
 *
 * Control remoto / gamepad:
 *  - Flechas: mover el puntero (en los bordes desplaza la pagina).
 *  - OK / A: clic. Mantener y mover: arrastrar.
 *  - MENU / Y: alternar entre puntero y flechas normales para la pagina.
 *  - ATRAS / B: pagina anterior; pulsar dos veces para salir.
 */
public class GcdWebViewActivity extends Activity
{
	public static final String EXTRA_URL = "gcd_url";
	public static final String DEFAULT_URL = "https://gamercb2026.github.io/Chart-Editor-GCD/";

	private static final int REQUEST_FILE_CHOOSER = 7301;
	private static final int REQUEST_STORAGE = 7302;

	private WebView webView;
	private ValueCallback<Uri[]> filePathCallback;

	// URL con la que se abrio la pantalla (SliceGCD, Google...).
	private String startUrl = DEFAULT_URL;
	// El puente de descargas solo se activa en SliceGCD, nunca en paginas externas.
	private boolean gcdMode = true;

	private static final long EXIT_CONFIRM_MS = 2500;

	private final Handler handler = new Handler(Looper.getMainLooper());
	private ProgressBar progressBar;
	private TextView errorView;
	private View cursor;
	private boolean cursorEnabled = true;
	private boolean loadFailed = false;
	private float cursorX = -1;
	private float cursorY = -1;
	private boolean left, right, up, down;
	private boolean pressing = false;
	private long pressDownTime;
	private long moveStartTime;
	private long lastBackTime;
	private boolean backPressed = false;

	// ---------------------------------------------------------------------
	// Llamadas desde Haxe (JNI)
	// ---------------------------------------------------------------------

	/**
	 * Abre la WebView. No se limita a Android TV: muchos TV Box (p. ej. RK3528) se anuncian como tablet.
	 */
	public static void open(String url)
	{
		final Activity main = Extension.mainActivity;
		if (main == null) return;

		final String target = (url == null || url.length() == 0) ? DEFAULT_URL : url;

		main.runOnUiThread(new Runnable()
		{
			@Override
			public void run()
			{
				Intent intent = new Intent(main, GcdWebViewActivity.class);
				intent.putExtra(EXTRA_URL, target);
				main.startActivity(intent);
			}
		});
	}

	// ---------------------------------------------------------------------
	// Activity
	// ---------------------------------------------------------------------

	@Override
	protected void onCreate(Bundle savedInstanceState)
	{
		super.onCreate(savedInstanceState);

		requestWindowFeature(Window.FEATURE_NO_TITLE);
		getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
		getWindow().setFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

		String requestedUrl = getIntent() != null ? getIntent().getStringExtra(EXTRA_URL) : null;
		startUrl = (requestedUrl == null || requestedUrl.length() == 0) ? DEFAULT_URL : requestedUrl;
		gcdMode = startUrl.startsWith(DEFAULT_URL);

		FrameLayout root = new FrameLayout(this);
		root.setBackgroundColor(Color.BLACK);

		webView = new WebView(this);
		webView.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		webView.setBackgroundColor(Color.BLACK);
		webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
		root.addView(webView);
		addOverlays(root);
		setContentView(root);

		configureWebView();
		hideSystemUI();

		// Android 6-9: pedir permiso de almacenamiento para guardar en Descargas.
		if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29
			&& checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
		{
			requestPermissions(new String[] { Manifest.permission.WRITE_EXTERNAL_STORAGE }, REQUEST_STORAGE);
		}

		if (savedInstanceState != null)
		{
			webView.restoreState(savedInstanceState);
		}
		else
		{
			webView.loadUrl(startUrl);
		}

		webView.setFocusable(true);
		webView.setFocusableInTouchMode(true);
		webView.requestFocus(View.FOCUS_DOWN);
	}

	private void addOverlays(FrameLayout root)
	{
		float density = getResources().getDisplayMetrics().density;

		progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
		progressBar.setMax(100);
		root.addView(progressBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (6 * density), Gravity.TOP));

		errorView = new TextView(this);
		errorView.setText("No se pudo cargar la pagina.\nRevisa la conexion y pulsa OK para reintentar.");
		errorView.setTextColor(Color.WHITE);
		errorView.setTextSize(22);
		errorView.setGravity(Gravity.CENTER);
		errorView.setBackgroundColor(Color.BLACK);
		errorView.setVisibility(View.GONE);
		errorView.setOnClickListener(new View.OnClickListener()
		{
			@Override
			public void onClick(View v)
			{
				retry();
			}
		});
		root.addView(errorView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		// Puntero: circulo cuyo centro es el punto del clic.
		int size = (int) (22 * density);
		GradientDrawable shape = new GradientDrawable();
		shape.setShape(GradientDrawable.OVAL);
		shape.setColor(0xB0FFFFFF);
		shape.setStroke((int) (3 * density), Color.BLACK);
		cursor = new View(this);
		cursor.setBackground(shape);
		cursor.setVisibility(View.INVISIBLE);
		root.addView(cursor, new FrameLayout.LayoutParams(size, size));
	}

	private void retry()
	{
		if (webView == null) return;
		loadFailed = false;
		errorView.setVisibility(View.GONE);
		String url = webView.getUrl();
		if (url == null || url.startsWith("about:") || url.startsWith("chrome-error:")) webView.loadUrl(startUrl);
		else webView.reload();
	}

	private void configureWebView()
	{
		WebSettings s = webView.getSettings();
		s.setJavaScriptEnabled(true);
		s.setJavaScriptCanOpenWindowsAutomatically(true);
		s.setDomStorageEnabled(true);   // localStorage (Archivar)
		s.setDatabaseEnabled(true);     // IndexedDB / WebSQL
		s.setCacheMode(WebSettings.LOAD_DEFAULT);
		s.setAllowFileAccess(true);
		s.setAllowContentAccess(true);
		s.setMediaPlaybackRequiresUserGesture(false);
		s.setLoadWithOverviewMode(true);
		s.setUseWideViewPort(true);
		s.setSupportZoom(false);
		s.setBuiltInZoomControls(false);
		s.setDisplayZoomControls(false);
		s.setTextZoom(100);
		s.setSupportMultipleWindows(false);
		if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(false);

		CookieManager.getInstance().setAcceptCookie(true);
		CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

		if (gcdMode) webView.addJavascriptInterface(new GcdBridge(), "GcdAndroid");

		webView.setWebViewClient(new WebViewClient()
		{
			@Override
			public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request)
			{
				return handleUrl(request.getUrl().toString());
			}

			@SuppressWarnings("deprecation")
			@Override
			public boolean shouldOverrideUrlLoading(WebView view, String url)
			{
				return handleUrl(url);
			}

			@Override
			public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon)
			{
				super.onPageStarted(view, url, favicon);
				loadFailed = false;
				injectDownloadHook();
			}

			@Override
			public void onPageFinished(WebView view, String url)
			{
				super.onPageFinished(view, url);
				injectDownloadHook();
				CookieManager.getInstance().flush();
				if (!loadFailed) errorView.setVisibility(View.GONE);
			}

			@Override
			public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error)
			{
				super.onReceivedError(view, request, error);
				if (request.isForMainFrame())
				{
					loadFailed = true;
					releasePointer();
					cursor.setVisibility(View.INVISIBLE);
					errorView.setVisibility(View.VISIBLE);
				}
			}

			// Android 8+: en equipos con poca RAM el renderizador puede morir; sin esto se cierra el juego.
			@Override
			public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail)
			{
				toast("La pagina se cerro por falta de memoria.");
				((ViewGroup) view.getParent()).removeView(view);
				view.destroy();
				webView = null;
				finish();
				return true;
			}
		});

		webView.setWebChromeClient(new WebChromeClient()
		{
			@Override
			public void onProgressChanged(WebView view, int newProgress)
			{
				progressBar.setProgress(newProgress);
				progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
			}

			@Override
			public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params)
			{
				return openFileChooser(callback, params);
			}
		});

		webView.setDownloadListener(new DownloadListener()
		{
			@Override
			public void onDownloadStart(String url, String userAgent, String contentDisposition, String mimeType, long contentLength)
			{
				handleDownload(url, userAgent, contentDisposition, mimeType);
			}
		});
	}

	private boolean handleUrl(String url)
	{
		if (url == null) return false;
		if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("about:")) return false;

		if (url.startsWith("blob:") || url.startsWith("data:"))
		{
			if (!gcdMode) return false;
			saveFromJs(url, null);
			return true;
		}

		try
		{
			startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
		}
		catch (Exception e) {}
		return true;
	}

	// ---------------------------------------------------------------------
	// Guardar / descargar archivos
	// ---------------------------------------------------------------------

	/**
	 * Script inyectado: guarda los Blob creados, retrasa su revocacion y
	 * desvia los clics en enlaces "download" (blob:/data:) hacia Java.
	 */
	private static final String DOWNLOAD_HOOK_JS =
		"(function(){" +
		"if(window.__gcdHook)return;window.__gcdHook=true;" +
		"var blobs={};" +
		"var oc=URL.createObjectURL.bind(URL),orv=URL.revokeObjectURL.bind(URL);" +
		"URL.createObjectURL=function(o){var u=oc(o);try{if(o instanceof Blob)blobs[u]=o;}catch(e){}return u;};" +
		"URL.revokeObjectURL=function(u){setTimeout(function(){delete blobs[u];orv(u);},60000);};" +
		"function send(blob,name){var r=new FileReader();r.onloadend=function(){GcdAndroid.saveBase64(String(r.result),name||'',blob.type||'');};r.readAsDataURL(blob);}" +
		"window.__gcdSave=function(url,name){" +
		"if(blobs[url]){send(blobs[url],name);return;}" +
		"fetch(url).then(function(x){return x.blob();}).then(function(b){send(b,name);}).catch(function(e){GcdAndroid.onError(String(e));});};" +
		"function isDl(a){if(!a||!a.href)return false;var h=String(a.href);return (h.indexOf('blob:')===0||h.indexOf('data:')===0)&&(a.hasAttribute('download')||h.indexOf('blob:')===0);}" +
		"var oclick=HTMLAnchorElement.prototype.click;" +
		"HTMLAnchorElement.prototype.click=function(){if(isDl(this)){window.__gcdSave(this.href,this.getAttribute('download')||'');return;}return oclick.apply(this,arguments);};" +
		"var ode=HTMLAnchorElement.prototype.dispatchEvent;" +
		"HTMLAnchorElement.prototype.dispatchEvent=function(ev){if(ev&&ev.type==='click'&&isDl(this)){window.__gcdSave(this.href,this.getAttribute('download')||'');return true;}return ode.apply(this,arguments);};" +
		"document.addEventListener('click',function(ev){var a=ev.target&&ev.target.closest?ev.target.closest('a'):null;if(isDl(a)){ev.preventDefault();ev.stopPropagation();window.__gcdSave(a.href,a.getAttribute('download')||'');}},true);" +
		"var owo=window.open;window.open=function(u){if(u&&(String(u).indexOf('blob:')===0||String(u).indexOf('data:')===0)){window.__gcdSave(String(u),'');return null;}return owo.apply(window,arguments);};" +
		"})();";

	private void injectDownloadHook()
	{
		if (gcdMode && webView != null) webView.evaluateJavascript(DOWNLOAD_HOOK_JS, null);
	}

	private void saveFromJs(String url, String fileName)
	{
		if (webView == null) return;
		String safeUrl = url.replace("\\", "\\\\").replace("'", "\\'");
		String safeName = fileName == null ? "" : fileName.replace("\\", "\\\\").replace("'", "\\'");
		webView.evaluateJavascript(DOWNLOAD_HOOK_JS + "window.__gcdSave('" + safeUrl + "','" + safeName + "');", null);
	}

	private void handleDownload(String url, String userAgent, String contentDisposition, String mimeType)
	{
		if (url == null) return;

		if (url.startsWith("blob:") || url.startsWith("data:"))
		{
			if (gcdMode) saveFromJs(url, null);
			return;
		}

		try
		{
			String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
			DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
			request.setMimeType(mimeType);
			String cookies = CookieManager.getInstance().getCookie(url);
			if (cookies != null) request.addRequestHeader("cookie", cookies);
			if (userAgent != null) request.addRequestHeader("User-Agent", userAgent);
			request.setTitle(fileName);
			request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
			request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
			DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
			if (dm != null) dm.enqueue(request);
			toast("Descargando: " + fileName);
		}
		catch (Exception e)
		{
			toast("No se pudo descargar: " + e.getMessage());
		}
	}

	private class GcdBridge
	{
		@JavascriptInterface
		public void saveBase64(String dataUrl, String fileName, String mimeType)
		{
			try
			{
				String mime = mimeType;
				String base64 = dataUrl;
				boolean isBase64 = true;
				int comma = dataUrl.indexOf(',');

				if (dataUrl.startsWith("data:") && comma > 0)
				{
					String header = dataUrl.substring(5, comma);
					base64 = dataUrl.substring(comma + 1);
					isBase64 = header.contains(";base64");
					String headerMime = header.split(";")[0];
					if ((mime == null || mime.length() == 0) && headerMime.length() > 0) mime = headerMime;
				}

				byte[] bytes = isBase64 ? Base64.decode(base64, Base64.DEFAULT) : URLDecoder.decode(base64, "UTF-8").getBytes("UTF-8");
				if (mime == null || mime.length() == 0) mime = "application/octet-stream";

				String name = cleanFileName(fileName, mime);
				String where = writeToDownloads(name, mime, bytes);
				toast("Guardado: " + where);
			}
			catch (Exception e)
			{
				toast("No se pudo guardar: " + e.getMessage());
			}
		}

		@JavascriptInterface
		public void onError(String message)
		{
			toast("No se pudo guardar: " + message);
		}
	}

	private static String cleanFileName(String fileName, String mime)
	{
		String name = fileName == null ? "" : fileName.trim();
		name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
		if (name.length() == 0)
		{
			String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
			name = "chart-editor-gcd-" + System.currentTimeMillis() + (ext != null ? "." + ext : "");
		}
		return name;
	}

	private String writeToDownloads(String name, String mime, byte[] bytes) throws Exception
	{
		if (Build.VERSION.SDK_INT >= 29)
		{
			ContentResolver resolver = getContentResolver();
			ContentValues values = new ContentValues();
			values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
			values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
			values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
			values.put(MediaStore.MediaColumns.IS_PENDING, 1);

			Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
			if (uri == null) throw new Exception("MediaStore");

			OutputStream out = resolver.openOutputStream(uri);
			if (out == null) throw new Exception("OutputStream");
			try { out.write(bytes); } finally { out.close(); }

			values.clear();
			values.put(MediaStore.MediaColumns.IS_PENDING, 0);
			resolver.update(uri, values, null, null);
			return Environment.DIRECTORY_DOWNLOADS + "/" + name;
		}

		File dir;
		boolean canPublic = Build.VERSION.SDK_INT < 23
			|| checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;

		if (canPublic) dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
		else dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
		if (dir == null) dir = getFilesDir();
		if (!dir.exists()) dir.mkdirs();

		File file = new File(dir, name);
		if (file.exists())
		{
			int dot = name.lastIndexOf('.');
			String base = dot > 0 ? name.substring(0, dot) : name;
			String ext = dot > 0 ? name.substring(dot) : "";
			int i = 1;
			while (file.exists()) file = new File(dir, base + " (" + (i++) + ")" + ext);
		}

		FileOutputStream out = new FileOutputStream(file);
		try { out.write(bytes); } finally { out.close(); }
		return file.getAbsolutePath();
	}

	// ---------------------------------------------------------------------
	// Importar archivos
	// ---------------------------------------------------------------------

	private boolean openFileChooser(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams params)
	{
		if (filePathCallback != null) filePathCallback.onReceiveValue(null);
		filePathCallback = callback;

		boolean multiple = params != null && params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;

		// Sin createChooser: este nunca lanza ActivityNotFoundException y en TV sin explorador quedaba un selector vacio.
		String[] actions = { Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT };
		for (String action : actions)
		{
			Intent intent = new Intent(action);
			intent.addCategory(Intent.CATEGORY_OPENABLE);
			intent.setType("*/*"); // .hxc/.frag/.json no tienen MIME fijo
			intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);

			try
			{
				startActivityForResult(intent, REQUEST_FILE_CHOOSER);
				return true;
			}
			catch (ActivityNotFoundException e) {}
		}

		filePathCallback = null;
		toast("Instala un explorador de archivos en la TV para importar.");
		return false;
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, Intent data)
	{
		if (requestCode == REQUEST_FILE_CHOOSER)
		{
			if (filePathCallback == null) return;

			Uri[] results = null;
			if (resultCode == Activity.RESULT_OK && data != null)
			{
				ClipData clip = data.getClipData();
				if (clip != null && clip.getItemCount() > 0)
				{
					results = new Uri[clip.getItemCount()];
					for (int i = 0; i < clip.getItemCount(); i++) results[i] = clip.getItemAt(i).getUri();
				}
				else if (data.getData() != null)
				{
					results = new Uri[] { data.getData() };
				}
			}

			filePathCallback.onReceiveValue(results);
			filePathCallback = null;
			return;
		}

		super.onActivityResult(requestCode, resultCode, data);
	}

	// ---------------------------------------------------------------------
	// Control remoto / ciclo de vida
	// ---------------------------------------------------------------------

	@Override
	public boolean dispatchKeyEvent(KeyEvent event)
	{
		int code = event.getKeyCode();
		boolean isDown = event.getAction() == KeyEvent.ACTION_DOWN;
		boolean firstDown = isDown && event.getRepeatCount() == 0;

		// Se actua al soltar: si se cierra al pulsar, el "soltar" llega al juego y tambien retrocede alli.
		if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_BUTTON_B)
		{
			if (firstDown) backPressed = true;
			else if (!isDown && backPressed)
			{
				backPressed = false;
				if (!event.isCanceled()) handleBack();
			}
			return true;
		}

		if (webView == null) return super.dispatchKeyEvent(event);

		if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_BUTTON_Y)
		{
			if (firstDown) toggleCursor();
			return true;
		}

		boolean isOk = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_BUTTON_A
			|| code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;

		if (errorView.getVisibility() == View.VISIBLE)
		{
			if (isOk && firstDown) retry();
			return isOk || super.dispatchKeyEvent(event);
		}

		// No se filtra por tipo de dispositivo: muchos controles de TV se anuncian como teclado completo.
		if (!cursorEnabled) return super.dispatchKeyEvent(event);

		if (isOk)
		{
			if (firstDown) pressPointer();
			else if (!isDown) releasePointer();
			return true;
		}

		switch (code)
		{
			case KeyEvent.KEYCODE_DPAD_LEFT: left = isDown; break;
			case KeyEvent.KEYCODE_DPAD_RIGHT: right = isDown; break;
			case KeyEvent.KEYCODE_DPAD_UP: up = isDown; break;
			case KeyEvent.KEYCODE_DPAD_DOWN: down = isDown; break;
			default: return super.dispatchKeyEvent(event);
		}

		handler.removeCallbacks(moveCursor);
		if (left || right || up || down)
		{
			if (firstDown) moveStartTime = SystemClock.uptimeMillis();
			showCursor();
			moveCursor.run();
		}
		return true;
	}

	@Override
	public boolean dispatchTouchEvent(MotionEvent event)
	{
		// Si se toca la pantalla de verdad, el puntero sobra.
		if (cursor != null) cursor.setVisibility(View.INVISIBLE);
		return super.dispatchTouchEvent(event);
	}

	private final Runnable moveCursor = new Runnable()
	{
		@Override
		public void run()
		{
			if (webView == null || !(left || right || up || down)) return;

			// Empieza lento para apuntar fino y acelera al mantener pulsado.
			long held = SystemClock.uptimeMillis() - moveStartTime;
			float step = webView.getWidth() / 320f + Math.min(held / 700f, 1f) * (webView.getWidth() / 90f);

			float nextX = cursorX + ((right ? step : 0) - (left ? step : 0));
			float nextY = cursorY + ((down ? step : 0) - (up ? step : 0));
			cursorX = Math.max(0, Math.min(nextX, webView.getWidth() - 1));
			cursorY = Math.max(0, Math.min(nextY, webView.getHeight() - 1));
			showCursor();

			if (pressing)
			{
				sendTouch(MotionEvent.ACTION_MOVE);
			}
			else
			{
				sendMouse(MotionEvent.ACTION_HOVER_MOVE, 0, 0);
				float h = nextX < 0 ? -0.5f : (nextX > cursorX ? 0.5f : 0);
				float v = nextY < 0 ? 0.5f : (nextY > cursorY ? -0.5f : 0);
				if (h != 0 || v != 0) sendMouse(MotionEvent.ACTION_SCROLL, h, v);
			}

			handler.postDelayed(this, 16);
		}
	};

	private void showCursor()
	{
		if (cursorX < 0)
		{
			cursorX = webView.getWidth() / 2f;
			cursorY = webView.getHeight() / 2f;
		}
		cursor.setX(cursorX - cursor.getLayoutParams().width / 2f);
		cursor.setY(cursorY - cursor.getLayoutParams().height / 2f);
		cursor.setVisibility(View.VISIBLE);
	}

	private void toggleCursor()
	{
		releasePointer();
		stopMoving();
		cursorEnabled = !cursorEnabled;
		if (cursorEnabled) showCursor();
		else cursor.setVisibility(View.INVISIBLE);
		toast(cursorEnabled ? "Modo puntero" : "Modo flechas (MENU para volver al puntero)");
	}

	private void stopMoving()
	{
		left = right = up = down = false;
		handler.removeCallbacks(moveCursor);
	}

	private void pressPointer()
	{
		if (pressing) return;
		showCursor();
		pressing = true;
		pressDownTime = SystemClock.uptimeMillis();
		sendTouch(MotionEvent.ACTION_DOWN);
	}

	private void releasePointer()
	{
		if (!pressing) return;
		pressing = false;
		sendTouch(MotionEvent.ACTION_UP);
	}

	private void sendTouch(int action)
	{
		if (webView == null) return;
		MotionEvent ev = MotionEvent.obtain(pressDownTime, SystemClock.uptimeMillis(), action, cursorX, cursorY, 0);
		ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
		webView.dispatchTouchEvent(ev);
		ev.recycle();
	}

	private void sendMouse(int action, float hScroll, float vScroll)
	{
		MotionEvent.PointerProperties props = new MotionEvent.PointerProperties();
		props.id = 0;
		props.toolType = MotionEvent.TOOL_TYPE_MOUSE;
		MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
		coords.x = cursorX;
		coords.y = cursorY;
		coords.setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll);
		coords.setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll);

		long now = SystemClock.uptimeMillis();
		MotionEvent ev = MotionEvent.obtain(now, now, action, 1, new MotionEvent.PointerProperties[] { props },
			new MotionEvent.PointerCoords[] { coords }, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
		webView.dispatchGenericMotionEvent(ev);
		ev.recycle();
	}

	private void handleBack()
	{
		if (webView != null && webView.canGoBack())
		{
			webView.goBack();
			return;
		}

		// Doble pulsacion para no perder el chart por un toque accidental.
		long now = SystemClock.uptimeMillis();
		if (webView == null || now - lastBackTime < EXIT_CONFIRM_MS) finish(); // vuelve al menu de opciones de FNF
		else
		{
			lastBackTime = now;
			toast("Pulsa ATRAS otra vez para salir");
		}
	}

	@Override
	public void onBackPressed()
	{
		handleBack();
	}

	private void hideSystemUI()
	{
		View decor = getWindow().getDecorView();
		decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
			| View.SYSTEM_UI_FLAG_LAYOUT_STABLE
			| View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
			| View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
			| View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
			| View.SYSTEM_UI_FLAG_FULLSCREEN);
	}

	@Override
	public void onWindowFocusChanged(boolean hasFocus)
	{
		super.onWindowFocusChanged(hasFocus);
		if (hasFocus)
		{
			hideSystemUI();
			if (webView != null && !webView.hasFocus()) webView.requestFocus();
		}
	}

	@Override
	protected void onSaveInstanceState(Bundle outState)
	{
		super.onSaveInstanceState(outState);
		if (webView != null) webView.saveState(outState);
	}

	@Override
	protected void onPause()
	{
		releasePointer();
		stopMoving();
		if (webView != null) webView.onPause();
		CookieManager.getInstance().flush();
		super.onPause();
	}

	@Override
	protected void onResume()
	{
		super.onResume();
		if (webView != null) webView.onResume();
	}

	@Override
	protected void onDestroy()
	{
		handler.removeCallbacks(moveCursor);
		if (filePathCallback != null)
		{
			filePathCallback.onReceiveValue(null);
			filePathCallback = null;
		}
		if (webView != null)
		{
			webView.stopLoading();
			webView.setWebChromeClient(null);
			webView.setWebViewClient(null);
			webView.destroy();
			webView = null;
		}
		super.onDestroy();
	}

	private void toast(final String message)
	{
		runOnUiThread(new Runnable()
		{
			@Override
			public void run()
			{
				Toast.makeText(GcdWebViewActivity.this, message, Toast.LENGTH_LONG).show();
			}
		});
	}
}
