package funkin.util.astc;

#if cpp
/**
 * Bindings to the native ASTC software decoder (`project/include/AstcDecoder.hpp`).
 */
@:build(funkin.util.macro.LinkerMacro.xml('project/Build.xml'))
@:include('AstcDecoder.hpp')
@:unreflective
extern class AstcNative
{
  /**
   * Decodes ASTC (LDR, 2D) blocks into RGBA pixels.
   *
   * @param blocks The compressed blocks, 16 bytes each, row by row. It must hold `ceil(width / blockW) * ceil(height / blockH)` blocks.
   * @param width The width of the image in pixels.
   * @param height The height of the image in pixels.
   * @param blockW The width of a block (4 to 12).
   * @param blockH The height of a block (4 to 12).
   * @param out The destination, `width * height * 4` bytes.
   * @return `false` if the block size isn't supported.
   */
  @:native('FNF_Astc_Decode')
  static function decode(blocks:cpp.RawConstPointer<cpp.UInt8>, width:Int, height:Int, blockW:Int, blockH:Int, out:cpp.RawPointer<cpp.UInt8>):Bool;
}
#end
