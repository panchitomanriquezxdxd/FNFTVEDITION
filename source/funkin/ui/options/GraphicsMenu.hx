package funkin.ui.options;

#if !(mobile || web)
import lime.ui.WindowVSyncMode;
#end

/**
 * The "Graphics" page of the options menu, inspired by the Graphics menu of Psych Engine.
 *
 * It reuses everything from the Preferences page (layout, touch support, descriptions...)
 * and only replaces the list of options.
 */
class GraphicsMenu extends PreferencesMenu
{
  /**
   * Create the menu items for each of the graphics options.
   */
  override function createPrefItems():Void
  {
    createPrefItemCheckbox('Low Quality',
      'When enabled, optional decorative stage props are hidden.\nImproves performance on weaker devices (stages must mark their props as optional).',
      function(value:Bool):Void
      {
        Preferences.lowQuality = value;
      }, Preferences.lowQuality);

    createPrefItemCheckbox('Anti-Aliasing',
      'When disabled, sprites look sharper but have jagged edges. Can improve performance.\nRestart the song to apply it everywhere.',
      function(value:Bool):Void
      {
        Preferences.antialiasing = value;
      }, Preferences.antialiasing);

    createPrefItemCheckbox('Shaders',
      'When disabled, gameplay shaders (note color effects, stage lighting...) are skipped.\nDisable them if you have visual glitches or low FPS.',
      function(value:Bool):Void
      {
        Preferences.shaders = value;
      }, Preferences.shaders);

    createPrefItemCheckbox('GPU Caching',
      'When enabled, textures are uploaded to the GPU while loading, which avoids stutters during songs.\nDisable it to use less video memory.',
      function(value:Bool):Void
      {
        Preferences.gpuCaching = value;
      }, Preferences.gpuCaching);

    // Disabled on mobile and web since the framerate is handled by the display there.
    #if !(mobile || web)
    createPrefItemEnum('VSync', "When enabled, the game attempts to match the framerate with your monitor's refresh rate.", [
      "Off" => WindowVSyncMode.OFF,
      "On" => WindowVSyncMode.ON,
      "Adaptive" => WindowVSyncMode.ADAPTIVE,
    ], function(key:String, value:WindowVSyncMode):Void
    {
      trace("Setting vsync mode to " + key);
      Preferences.vsyncMode = value;
    }, switch (Preferences.vsyncMode)
      {
        case WindowVSyncMode.OFF:
          "Off";
        case WindowVSyncMode.ON:
          "On";
        case WindowVSyncMode.ADAPTIVE:
          "Adaptive";
      });
    createPrefItemCheckbox('Unlocked Framerate', 'When enabled, the framerate is unlocked.\nThis setting is mutually exclusive with FPS.',
      function(value:Bool):Void
      {
        Preferences.unlockedFramerate = value;
      }, Preferences.unlockedFramerate);
    createPrefItemNumber('FPS', 'The maximum framerate that the game targets.\nThis setting is mutually exclusive with Unlocked Framerate.',
      function(value:Float)
      {
        Preferences.framerate = Std.int(value);
      }, null, Preferences.framerate, 30, 500, 5, 0);
    #end
  }
}
