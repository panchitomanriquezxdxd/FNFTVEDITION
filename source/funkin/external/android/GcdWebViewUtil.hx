package funkin.external.android;

#if android
/**
 * Abre SliceGCD (Chart Editor GCD) o Google en una WebView a pantalla completa.
 */
class GcdWebViewUtil
{
  public static final URL:String = 'https://gamercb2026.github.io/Chart-Editor-GCD/';

  public static final GOOGLE_URL:String = 'https://www.google.com/';

  /**
   * Abre la WebView de SliceGCD.
   */
  public static function open():Void
  {
    openUrl(URL);
  }

  /**
   * Abre Google en la WebView.
   */
  public static function openGoogle():Void
  {
    openUrl(GOOGLE_URL);
  }

  /**
   * Abre la WebView a pantalla completa con la URL indicada.
   */
  public static function openUrl(url:String):Void
  {
    final openJNI:Null<Dynamic> = JNIUtil.createStaticMethod('funkin/util/GcdWebViewActivity', 'open', '(Ljava/lang/String;)V');

    if (openJNI != null)
    {
      openJNI(url);
    }
  }
}
#end
