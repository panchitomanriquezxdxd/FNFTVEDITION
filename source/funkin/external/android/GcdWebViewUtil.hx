package funkin.external.android;

#if android
/**
 * Abre SliceGCD (Chart Editor GCD) en una WebView a pantalla completa.
 */
class GcdWebViewUtil
{
  public static final URL:String = 'https://gamercb2026.github.io/Chart-Editor-GCD/';

  /**
   * Abre la WebView de SliceGCD.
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
