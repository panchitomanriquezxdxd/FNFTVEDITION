package funkin.util;

#if android
import lime.graphics.opengl.GL;
#end

/**
 * How demanding the GPU ("chip") of the current device is expected to be for the game.
 */
enum abstract GpuTier(String) to String
{
  /**
   * The GPU couldn't be detected. Nothing is changed.
   */
  var Unknown = 'unknown';

  /**
   * Old or weak GPU, typical of cheap TV boxes (Mali-400/450, PowerVR SGX, Vivante, VideoCore IV, Adreno 2xx/3xx...).
   */
  var Low = 'low';

  /**
   * Any other GPU.
   */
  var Normal = 'normal';
}

/**
 * Detects the GPU of the device and picks lighter graphics defaults on weak chips, such as the ones in TV boxes.
 * The player can always change them afterwards from Options > Graphics.
 */
@:nullSafety
class DeviceProfile
{
  /**
   * Parts of the GPU name (lowercase) that identify a weak GPU.
   */
  static final LOW_END_GPUS:Array<String> = [
    'mali-4', // Mali-400 / 450 / 470 (RK3228, RK3318, RK3328, RK3528, Amlogic S805/S905/S905X/S905W, Allwinner H3...)
    'mali-t6', // Mali-T6xx
    'mali-t720', // Allwinner H6...
    'powervr sgx',
    'vivante',
    'videocore',
    'adreno (tm) 2',
    'adreno (tm) 3',
    'swiftshader', // Software rendering.
    'llvmpipe',
    'softpipe'
  ];

  /**
   * The name of the GPU, or `Unknown` if it couldn't be detected.
   */
  public static var gpuName(default, null):String = 'Unknown';

  /**
   * The biggest texture size the GPU supports, or `0` if it couldn't be detected.
   * Weak GPUs (Mali-400/450...) are usually limited to 4096.
   */
  public static var maxTextureSize(default, null):Int = 0;

  /**
   * How demanding the detected GPU is.
   */
  public static var tier(default, null):GpuTier = GpuTier.Unknown;

  /**
   * Whether the detected GPU is considered weak.
   */
  public static var isLowEnd(get, never):Bool;

  static function get_isLowEnd():Bool
  {
    return tier == GpuTier.Low;
  }

  /**
   * Reads the GPU information from the graphics driver. Needs the rendering context, so call it after the game has started.
   */
  public static function init():Void
  {
    #if android
    var driverInfo:String = FlxG?.stage?.context3D?.driverInfo ?? '';

    // The driver info looks like "OpenGL Vendor=ARM Renderer=Mali-450 MP Version=OpenGL ES 2.0 ..."
    var rendererRegex:EReg = ~/Renderer=(.*?) Version=/;
    gpuName = rendererRegex.match(driverInfo) ? rendererRegex.matched(1) : (driverInfo != '' ? driverInfo : 'Unknown');

    try
    {
      var size:Dynamic = GL.getParameter(GL.MAX_TEXTURE_SIZE);
      if (size != null) maxTextureSize = Std.int(size);
    }
    catch (e:Dynamic)
    {
      trace('[DeviceProfile] Could not read the max texture size: $e');
    }

    tier = classify(driverInfo);
    trace('[DeviceProfile] GPU "$gpuName", max texture size $maxTextureSize, tier ${tier}');
    #end
  }

  /**
   * Decides how demanding a GPU is from its driver info / name.
   */
  public static function classify(gpuInfo:String):GpuTier
  {
    if (gpuInfo == '') return GpuTier.Unknown;

    var info:String = gpuInfo.toLowerCase();

    for (lowEndGpu in LOW_END_GPUS)
    {
      if (info.indexOf(lowEndGpu) != -1) return GpuTier.Low;
    }

    return GpuTier.Normal;
  }

  /**
   * On the first launch with a detected GPU, enables lighter graphics options if the GPU is weak.
   * It only runs once, so it never overrides what the player chooses later.
   */
  public static function applyFirstLaunchDefaults():Void
  {
    if (Preferences.deviceProfileApplied) return;

    // The GPU wasn't detected, try again on the next launch.
    if (tier == GpuTier.Unknown) return;

    if (tier == GpuTier.Low)
    {
      trace('[DeviceProfile] Weak GPU detected, using lighter graphics options.');
      Preferences.lowQuality = true;
      Preferences.shaders = false;
      Preferences.gpuCaching = false;
    }

    Preferences.deviceProfileApplied = true;
  }
}
