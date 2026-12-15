package funkin.util.astc;

#if sys
import haxe.io.Bytes;
import haxe.io.Path;
import lime.graphics.Image;
import lime.graphics.ImageBuffer;
import lime.graphics.ImageFileFormat;
import lime.utils.UInt8Array;
import sys.FileSystem;
import sys.io.File;

using StringTools;

/**
 * Result of reading an `.astc` file.
 */
typedef AstcImage =
{
  var width:Int;
  var height:Int;

  /**
   * RGBA, 8 bits per channel, not premultiplied.
   */
  var rgba:Bytes;
}

/**
 * Converts `.astc` textures into PNGs.
 *
 * Some devices (TV boxes with Mali-400/450 GPUs, for example) can't use ASTC textures, so mods made for mobile
 * would show up black. Before the mods are loaded, every `.astc` file found in the mods folder is decoded on the CPU,
 * saved as a PNG next to it, and the `.astc` is deleted once the PNG is safely on disk.
 */
@:nullSafety
class AstcConverter
{
  static final MAGIC:Int = 0x5CA1AB13;
  static final HEADER_SIZE:Int = 16;

  /**
   * Images bigger than this (in pixels) are skipped, to avoid running out of memory on small devices.
   */
  static final MAX_PIXELS:Int = 16384 * 4096;

  /**
   * Finds every `.astc` file inside `folder` (recursively) and converts it into a PNG.
   * Does nothing if the folder doesn't exist, or if the platform can't decode ASTC.
   *
   * @param folder The folder to scan, such as the mods folder.
   * @return The number of files that were converted.
   */
  public static function convertFolder(folder:String):Int
  {
    #if cpp
    if (!FileSystem.exists(folder) || !FileSystem.isDirectory(folder)) return 0;

    var files:Array<String> = [];
    findAstcFiles(folder, files);
    if (files.length == 0) return 0;

    trace('[ASTC] Found ${files.length} ASTC texture(s) in "$folder", converting them to PNG...');

    var converted:Int = 0;
    for (file in files)
    {
      if (convertFile(file)) converted++;
    }

    trace('[ASTC] Converted $converted / ${files.length} texture(s).');
    return converted;
    #else
    return 0;
    #end
  }

  /**
   * Converts a single `.astc` file into a PNG with the same name, and deletes the `.astc` if it worked.
   * If the PNG already exists, it's kept as it is and the `.astc` is just deleted.
   *
   * @param path The path of the `.astc` file.
   * @return Whether the file was converted (or replaced by an existing PNG).
   */
  public static function convertFile(path:String):Bool
  {
    #if cpp
    var pngPath:String = Path.withoutExtension(path) + '.png';

    try
    {
      if (FileSystem.exists(pngPath))
      {
        // The mod already ships a PNG for this texture, which is what the game will use.
        FileSystem.deleteFile(path);
        return true;
      }

      var image:Null<AstcImage> = decode(File.getBytes(path));
      if (image == null)
      {
        trace('[ASTC] Skipped "$path": unsupported or invalid ASTC file.');
        return false;
      }

      var buffer:ImageBuffer = new ImageBuffer(UInt8Array.fromBytes(image.rgba), image.width, image.height, 32, lime.graphics.PixelFormat.RGBA32);
      var png:Null<Bytes> = new Image(buffer).encode(ImageFileFormat.PNG);
      if (png == null || png.length == 0)
      {
        trace('[ASTC] Skipped "$path": the PNG could not be encoded.');
        return false;
      }

      // Write to a temporary file first, so a crash half way never leaves a broken PNG behind.
      var tempPath:String = pngPath + '.tmp';
      File.saveBytes(tempPath, png);

      if (!FileSystem.exists(tempPath) || FileSystem.stat(tempPath).size != png.length)
      {
        trace('[ASTC] Skipped "$path": the PNG could not be saved.');
        if (FileSystem.exists(tempPath)) FileSystem.deleteFile(tempPath);
        return false;
      }

      FileSystem.rename(tempPath, pngPath);
      FileSystem.deleteFile(path);
      trace('[ASTC] "$path" -> "$pngPath" (${image.width}x${image.height})');
      return true;
    }
    catch (e:Dynamic)
    {
      trace('[ASTC] Failed to convert "$path": $e');
      return false;
    }
    #else
    return false;
    #end
  }

  /**
   * Decodes the contents of an `.astc` file.
   *
   * @param data The bytes of the file.
   * @return The pixels of the image, or `null` if the file is invalid or uses something unsupported (3D textures...).
   */
  public static function decode(data:Bytes):Null<AstcImage>
  {
    #if cpp
    if (data.length < HEADER_SIZE) return null;
    if (data.getInt32(0) != MAGIC) return null;

    var blockW:Int = data.get(4);
    var blockH:Int = data.get(5);
    var blockD:Int = data.get(6);
    var width:Int = data.get(7) | (data.get(8) << 8) | (data.get(9) << 16);
    var height:Int = data.get(10) | (data.get(11) << 8) | (data.get(12) << 16);
    var depth:Int = data.get(13) | (data.get(14) << 8) | (data.get(15) << 16);

    if (blockD != 1 || depth != 1) return null; // 3D textures.
    if (blockW < 4 || blockW > 12 || blockH < 4 || blockH > 12) return null;
    if (width <= 0 || height <= 0 || width * height > MAX_PIXELS) return null;

    var blocksX:Int = Std.int((width + blockW - 1) / blockW);
    var blocksY:Int = Std.int((height + blockH - 1) / blockH);
    if (data.length < HEADER_SIZE + blocksX * blocksY * 16) return null; // Truncated file.

    var blocks:Bytes = data.sub(HEADER_SIZE, blocksX * blocksY * 16);
    var rgba:Bytes = Bytes.alloc(width * height * 4);

    var blocksData:haxe.io.BytesData = blocks.getData();
    var rgbaData:haxe.io.BytesData = rgba.getData();
    var ok:Bool = AstcNative.decode(cpp.Pointer.ofArray(blocksData).constRaw, width, height, blockW, blockH, cpp.Pointer.ofArray(rgbaData).raw);

    return ok ? {width: width, height: height, rgba: rgba} : null;
    #else
    return null;
    #end
  }

  #if cpp
  static function findAstcFiles(folder:String, result:Array<String>):Void
  {
    var entries:Array<String> = [];
    try
    {
      entries = FileSystem.readDirectory(folder);
    }
    catch (e:Dynamic)
    {
      trace('[ASTC] Could not read "$folder": $e');
      return;
    }

    for (entry in entries)
    {
      var path:String = Path.join([folder, entry]);

      try
      {
        if (FileSystem.isDirectory(path))
        {
          findAstcFiles(path, result);
        }
        else if (entry.toLowerCase().endsWith('.astc'))
        {
          result.push(path);
        }
      }
      catch (e:Dynamic)
      {
        trace('[ASTC] Could not check "$path": $e');
      }
    }
  }
  #end
}
#end
