package funkin.external.android;

#if android
/**
 * Abre Chart Editor GCD en una WebView a pantalla completa (solo Android TV / TV Box).
 */
class GcdWebViewUtil
{
  public static final URL:String = 'https://gamercb2026.github.io/Chart-Editor-GCD/';

  /**
   * true si el dispositivo es un Android TV / TV Box.
   */
  public static function isTelevision():Bool
  {
    final isTelevisionJNI:Null<Dynamic> = JNIUtil.createStaticMethod('funkin/util/GcdWebViewActivity', 'isTelevision', '()Z');

    if (isTelevisionJNI != null)
    {
      return isTelevisionJNI() == true;
    }

    return false;
  }

  /**
   * Abre la WebView de Chart Editor GCD.
   */
  public static function open():Void
  {
    final openJNI:Null<Dynamic> = JNIUtil.createStaticMethod('funkin/util/GcdWebViewActivity', 'open', '(Ljava/lang/String;)V');

    if (openJNI != null)
    {
      openJNI(URL);
    }
  }
}
#end
