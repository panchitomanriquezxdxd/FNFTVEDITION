#pragma once

#include <stdint.h>
#include <string.h>
#include <vector>

// Software decoder for ASTC LDR 2D textures, written from the Khronos Data Format Specification (ASTC chapter).
// It is used to convert `.astc` textures into PNGs on devices that can't decode them (e.g. TV boxes with Mali-400/450 GPUs).
//
// It was checked block by block against a GPU's own decoder (llvmpipe, all 14 square/rectangular block sizes,
// millions of random blocks): the output matches exactly. HDR endpoint modes are not supported (PNG can't hold them),
// and neither are invalid blocks. Both come out as magenta, which is what GPUs do for invalid blocks.
namespace fnfastc
{
  // Quantization ranges of the Integer Sequence Encoding: {levels, bits, trits, quints}.
  static const int RANGES[21][4] = {
    {2, 1, 0, 0}, {3, 0, 1, 0}, {4, 2, 0, 0}, {5, 0, 0, 1}, {6, 1, 1, 0}, {8, 3, 0, 0}, {10, 1, 0, 1},
    {12, 2, 1, 0}, {16, 4, 0, 0}, {20, 2, 0, 1}, {24, 3, 1, 0}, {32, 5, 0, 0}, {40, 3, 0, 1}, {48, 4, 1, 0},
    {64, 6, 0, 0}, {80, 4, 0, 1}, {96, 5, 1, 0}, {128, 7, 0, 0}, {160, 5, 0, 1}, {192, 6, 1, 0}, {256, 8, 0, 0}};

  static inline int getBits(const uint8_t* d, int pos, int count)
  {
    int out = 0;
    for (int i = 0; i < count; i++)
    {
      int p = pos + i;
      if (p < 128) out |= ((d[p >> 3] >> (p & 7)) & 1) << i;
    }
    return out;
  }

  static inline int iseBits(int n, int range)
  {
    return n * RANGES[range][1] + (RANGES[range][2] ? (8 * n + 4) / 5 : 0) + (RANGES[range][3] ? (7 * n + 2) / 3 : 0);
  }

  struct Reader
  {
    const uint8_t* data;
    int pos;
    int end;

    int read(int count)
    {
      int available = end - pos;
      if (available < 0) available = 0;
      int out = getBits(data, pos, count < available ? count : available);
      pos += count;
      return out;
    }
  };

  // Decodes `n` values. `m` receives the plain bits of each value and `t` its trit or quint.
  static inline void decodeIse(const uint8_t* d, int pos, int n, int range, int* m, int* t)
  {
    int bits = RANGES[range][1];
    Reader r = {d, pos, pos + iseBits(n, range)};

    if (RANGES[range][2])
    {
      for (int i = 0; i < n; i += 5)
      {
        int mm[5], T = 0, tt[5];
        mm[0] = r.read(bits);
        T |= r.read(2);
        mm[1] = r.read(bits);
        T |= r.read(2) << 2;
        mm[2] = r.read(bits);
        T |= r.read(1) << 4;
        mm[3] = r.read(bits);
        T |= r.read(2) << 5;
        mm[4] = r.read(bits);
        T |= r.read(1) << 7;

        int C;
        if (((T >> 2) & 7) == 7)
        {
          C = (((T >> 5) & 7) << 2) | (T & 3);
          tt[4] = tt[3] = 2;
        }
        else
        {
          C = T & 31;
          if (((T >> 5) & 3) == 3)
          {
            tt[4] = 2;
            tt[3] = (T >> 7) & 1;
          }
          else
          {
            tt[4] = (T >> 7) & 1;
            tt[3] = (T >> 5) & 3;
          }
        }

        if ((C & 3) == 3)
        {
          tt[2] = 2;
          tt[1] = (C >> 4) & 1;
          tt[0] = (((C >> 3) & 1) << 1) | (((C >> 2) & 1) & ~((C >> 3) & 1));
        }
        else if (((C >> 2) & 3) == 3)
        {
          tt[2] = 2;
          tt[1] = 2;
          tt[0] = C & 3;
        }
        else
        {
          tt[2] = (C >> 4) & 1;
          tt[1] = (C >> 2) & 3;
          tt[0] = (((C >> 1) & 1) << 1) | ((C & 1) & ~((C >> 1) & 1));
        }

        for (int j = 0; j < 5 && i + j < n; j++)
        {
          m[i + j] = mm[j];
          t[i + j] = tt[j];
        }
      }
    }
    else if (RANGES[range][3])
    {
      for (int i = 0; i < n; i += 3)
      {
        int mm[3], Q = 0, qq[3];
        mm[0] = r.read(bits);
        Q |= r.read(3);
        mm[1] = r.read(bits);
        Q |= r.read(2) << 3;
        mm[2] = r.read(bits);
        Q |= r.read(2) << 5;

        if (((Q >> 1) & 3) == 3 && ((Q >> 5) & 3) == 0)
        {
          int q0 = Q & 1;
          qq[2] = (q0 << 2) | ((((Q >> 4) & 1) & ~q0) << 1) | (((Q >> 3) & 1) & ~q0);
          qq[1] = qq[0] = 4;
        }
        else
        {
          int C;
          if (((Q >> 1) & 3) == 3)
          {
            qq[2] = 4;
            C = (((Q >> 3) & 3) << 3) | ((~(Q >> 5) & 3) << 1) | (Q & 1);
          }
          else
          {
            qq[2] = (Q >> 5) & 3;
            C = Q & 31;
          }

          if ((C & 7) == 5)
          {
            qq[1] = 4;
            qq[0] = (C >> 3) & 3;
          }
          else
          {
            qq[1] = (C >> 3) & 3;
            qq[0] = C & 7;
          }
        }

        for (int j = 0; j < 3 && i + j < n; j++)
        {
          m[i + j] = mm[j];
          t[i + j] = qq[j];
        }
      }
    }
    else
    {
      for (int i = 0; i < n; i++)
      {
        m[i] = r.read(bits);
        t[i] = 0;
      }
    }
  }

  static inline int replicate(int value, int bits, int toBits)
  {
    int out = 0;
    for (int shift = toBits - bits; shift > -bits; shift -= bits)
      out |= shift >= 0 ? value << shift : value >> -shift;
    return out;
  }

  static inline int unquantizeWeight(int m, int t, int range)
  {
    int bits = RANGES[range][1], trits = RANGES[range][2], quints = RANGES[range][3];
    int w;

    if (!trits && !quints) w = replicate(m, bits, 6);
    else if (bits == 0)
    {
      static const int TRIT[3] = {0, 32, 63};
      static const int QUINT[5] = {0, 16, 32, 47, 63};
      w = trits ? TRIT[t] : QUINT[t];
    }
    else
    {
      int A = (m & 1) ? 0x7F : 0;
      int b = (m >> 1) & 1;
      int B = 0, C = 0;
      if (trits)
      {
        if (bits == 1) C = 50;
        else if (bits == 2) { C = 23; B = b * 0x45; }
        else { C = 11; B = ((m >> 1) & 3) * 0x21; }
      }
      else
      {
        if (bits == 1) C = 28;
        else { C = 13; B = b * 0x42; }
      }
      int T = (t * C + B) ^ A;
      w = (A & 0x20) | (T >> 2);
    }

    return w > 32 ? w + 1 : w;
  }

  static inline int unquantizeColor(int m, int t, int range)
  {
    int bits = RANGES[range][1], trits = RANGES[range][2];
    if (!trits && !RANGES[range][3]) return replicate(m, bits, 8);

    int A = (m & 1) ? 0x1FF : 0;
    int x = m >> 1;
    int B = 0, C = 0;
    if (trits)
    {
      switch (bits)
      {
        case 1: C = 204; break;
        case 2: C = 93; B = x * 0x116; break;
        case 3: C = 44; B = x * 0x85; break;
        case 4: C = 22; B = x * 0x41; break;
        case 5: C = 11; B = (x << 5) | (x >> 2); break;
        default: C = 5; B = (x << 4) | (x >> 4); break;
      }
    }
    else
    {
      switch (bits)
      {
        case 1: C = 113; break;
        case 2: C = 54; B = x * 0x10C; break;
        case 3: C = 26; B = (x << 7) | (x << 1) | (x >> 1); break;
        case 4: C = 13; B = (x << 6) | (x >> 1); break;
        default: C = 6; B = (x << 5) | (x >> 3); break;
      }
    }

    int T = (t * C + B) ^ A;
    return (A & 0x80) | (T >> 2);
  }

  static inline uint32_t hash52(uint32_t p)
  {
    p ^= p >> 15;
    p -= p << 17;
    p += p << 7;
    p += p << 4;
    p ^= p >> 5;
    p += p << 16;
    p ^= p >> 7;
    p ^= p >> 3;
    p ^= p << 6;
    p ^= p >> 17;
    return p;
  }

  static inline int selectPartition(int seed, int x, int y, int count, bool small)
  {
    if (small) { x <<= 1; y <<= 1; }
    seed += (count - 1) * 1024;
    uint32_t n = hash52((uint32_t) seed);

    int s[8];
    for (int i = 0; i < 8; i++)
    {
      s[i] = (n >> (i * 4)) & 0xF;
      s[i] *= s[i];
    }

    int sh1, sh2;
    if (seed & 1)
    {
      sh1 = (seed & 2) ? 4 : 5;
      sh2 = (count == 3) ? 6 : 5;
    }
    else
    {
      sh1 = (count == 3) ? 6 : 5;
      sh2 = (seed & 2) ? 4 : 5;
    }

    int a = (s[0] >> sh1) * x + (s[1] >> sh2) * y + (n >> 14);
    int b = (s[2] >> sh1) * x + (s[3] >> sh2) * y + (n >> 10);
    int c = (s[4] >> sh1) * x + (s[5] >> sh2) * y + (n >> 6);
    int d = (s[6] >> sh1) * x + (s[7] >> sh2) * y + (n >> 2);
    a &= 0x3F;
    b &= 0x3F;
    c &= 0x3F;
    d &= 0x3F;
    if (count < 4) d = 0;
    if (count < 3) c = 0;

    if (a >= b && a >= c && a >= d) return 0;
    if (b >= c && b >= d) return 1;
    return c >= d ? 2 : 3;
  }

  static inline int clamp255(int v)
  {
    return v < 0 ? 0 : (v > 255 ? 255 : v);
  }

  static inline void transfer(int& a, int& b)
  {
    b >>= 1;
    b |= a & 0x80;
    a >>= 1;
    a &= 0x3F;
    if (a & 0x20) a -= 0x40;
  }

  static inline void setColor(int* e, int r, int g, int b, int a)
  {
    e[0] = clamp255(r);
    e[1] = clamp255(g);
    e[2] = clamp255(b);
    e[3] = clamp255(a);
  }

  static inline void blueContract(int* e, int r, int g, int b, int a)
  {
    setColor(e, (r + b) >> 1, (g + b) >> 1, b, a);
  }

  // Returns false for HDR endpoint modes, which can't be represented in a PNG.
  static inline bool endpoints(int mode, const int* in, int* e0, int* e1)
  {
    int v[8] = {0, 0, 0, 0, 0, 0, 0, 0};
    for (int i = 0; i < ((mode >> 2) + 1) * 2; i++) v[i] = in[i];

    switch (mode)
    {
      case 0:
        setColor(e0, v[0], v[0], v[0], 255);
        setColor(e1, v[1], v[1], v[1], 255);
        return true;
      case 1:
      {
        int l0 = (v[0] >> 2) | (v[1] & 0xC0);
        int l1 = l0 + (v[1] & 0x3F);
        setColor(e0, l0, l0, l0, 255);
        setColor(e1, l1, l1, l1, 255);
        return true;
      }
      case 4:
        setColor(e0, v[0], v[0], v[0], v[2]);
        setColor(e1, v[1], v[1], v[1], v[3]);
        return true;
      case 5:
        transfer(v[1], v[0]);
        transfer(v[3], v[2]);
        setColor(e0, v[0], v[0], v[0], v[2]);
        setColor(e1, v[0] + v[1], v[0] + v[1], v[0] + v[1], v[2] + v[3]);
        return true;
      case 6:
      case 10:
        setColor(e0, (v[0] * v[3]) >> 8, (v[1] * v[3]) >> 8, (v[2] * v[3]) >> 8, mode == 10 ? v[4] : 255);
        setColor(e1, v[0], v[1], v[2], mode == 10 ? v[5] : 255);
        return true;
      case 8:
      case 12:
      {
        int a0 = mode == 12 ? v[6] : 255, a1 = mode == 12 ? v[7] : 255;
        if (v[1] + v[3] + v[5] >= v[0] + v[2] + v[4])
        {
          setColor(e0, v[0], v[2], v[4], a0);
          setColor(e1, v[1], v[3], v[5], a1);
        }
        else
        {
          blueContract(e0, v[1], v[3], v[5], a1);
          blueContract(e1, v[0], v[2], v[4], a0);
        }
        return true;
      }
      case 9:
      case 13:
      {
        transfer(v[1], v[0]);
        transfer(v[3], v[2]);
        transfer(v[5], v[4]);
        int a0 = 255, a1 = 255;
        if (mode == 13)
        {
          transfer(v[7], v[6]);
          a0 = v[6];
          a1 = v[6] + v[7];
        }
        if (v[1] + v[3] + v[5] >= 0)
        {
          setColor(e0, v[0], v[2], v[4], a0);
          setColor(e1, v[0] + v[1], v[2] + v[3], v[4] + v[5], a1);
        }
        else
        {
          blueContract(e0, v[0] + v[1], v[2] + v[3], v[4] + v[5], a1);
          blueContract(e1, v[0], v[2], v[4], a0);
        }
        return true;
      }
      default:
        return false;
    }
  }

  static inline void fill(uint8_t* out, int stride, int bw, int bh, int r, int g, int b, int a)
  {
    for (int y = 0; y < bh; y++)
      for (int x = 0; x < bw; x++)
      {
        uint8_t* p = out + y * stride + x * 4;
        p[0] = r;
        p[1] = g;
        p[2] = b;
        p[3] = a;
      }
  }

  // Decodes one 16 byte block into `bw` x `bh` RGBA pixels. Invalid blocks come out magenta, like on a GPU.
  static inline void decodeBlock(const uint8_t* d, int bw, int bh, uint8_t* out, int stride)
  {
#define FNF_ASTC_ERROR { fill(out, stride, bw, bh, 255, 0, 255, 255); return; }
    int mode = getBits(d, 0, 11);

    // Void extent: a single color for the whole block.
    if ((mode & 0x1FF) == 0x1FC)
    {
      if (getBits(d, 9, 1) || getBits(d, 10, 2) != 3) FNF_ASTC_ERROR
      int s0 = getBits(d, 12, 13), s1 = getBits(d, 25, 13), t0 = getBits(d, 38, 13), t1 = getBits(d, 51, 13);
      bool allOnes = s0 == 0x1FFF && s1 == 0x1FFF && t0 == 0x1FFF && t1 == 0x1FFF;
      if (!allOnes && (s0 >= s1 || t0 >= t1)) FNF_ASTC_ERROR
      fill(out, stride, bw, bh, d[9], d[11], d[13], d[15]);
      return;
    }

    int r, W, H, highPrecision = (mode >> 9) & 1, dual = (mode >> 10) & 1;
    int A = (mode >> 5) & 3;
    if (mode & 3)
    {
      r = ((mode >> 4) & 1) | ((mode & 3) << 1);
      int B = (mode >> 7) & 3;
      switch ((mode >> 2) & 3)
      {
        case 0: W = B + 4; H = A + 2; break;
        case 1: W = B + 8; H = A + 2; break;
        case 2: W = A + 2; H = B + 8; break;
        default:
          if (mode & 0x100) { W = (B & 1) + 2; H = A + 2; }
          else { W = A + 2; H = (B & 1) + 6; }
          break;
      }
    }
    else
    {
      if (((mode >> 2) & 3) == 0) FNF_ASTC_ERROR
      r = ((mode >> 4) & 1) | (((mode >> 2) & 3) << 1);
      switch ((mode >> 7) & 3)
      {
        case 0: W = 12; H = A + 2; break;
        case 1: W = A + 2; H = 12; break;
        case 2:
          W = A + 6;
          H = ((mode >> 9) & 3) + 6;
          highPrecision = 0;
          dual = 0;
          break;
        default:
          if (A == 0) { W = 6; H = 10; }
          else if (A == 1) { W = 10; H = 6; }
          else FNF_ASTC_ERROR
          break;
      }
    }

    int weightRange = r - 2 + (highPrecision ? 6 : 0);
    int planes = dual + 1;
    int weightCount = W * H * planes;
    if (W > bw || H > bh || weightCount > 64) FNF_ASTC_ERROR
    int weightBits = iseBits(weightCount, weightRange);
    if (weightBits < 24 || weightBits > 96) FNF_ASTC_ERROR

    int parts = getBits(d, 11, 2) + 1;
    if (dual && parts == 4) FNF_ASTC_ERROR

    int cem[4] = {0, 0, 0, 0};
    int seed = 0, colorStart, extraBits = 0;
    if (parts == 1)
    {
      cem[0] = getBits(d, 13, 4);
      colorStart = 17;
    }
    else
    {
      seed = getBits(d, 13, 10);
      colorStart = 29;
      int encoded = getBits(d, 23, 6);
      if ((encoded & 3) == 0)
      {
        for (int i = 0; i < parts; i++) cem[i] = encoded >> 2;
      }
      else
      {
        extraBits = 3 * parts - 4;
        encoded |= getBits(d, 128 - weightBits - extraBits, extraBits) << 6;
        int baseClass = (encoded & 3) - 1;
        for (int i = 0; i < parts; i++)
        {
          int c = (encoded >> (2 + i)) & 1;
          int m = (encoded >> (2 + parts + 2 * i)) & 3;
          cem[i] = ((baseClass + c) << 2) | m;
        }
      }
    }

    int below = 128 - weightBits - extraBits;
    int ccs = -1;
    if (dual)
    {
      below -= 2;
      ccs = getBits(d, below, 2);
    }

    int colorCount = 0;
    for (int i = 0; i < parts; i++) colorCount += ((cem[i] >> 2) + 1) * 2;
    int colorBits = below - colorStart;
    if (colorCount > 18) FNF_ASTC_ERROR

    // Use the biggest color range that fits. Fewer than 6 levels is not allowed.
    int colorRange = 20;
    while (colorRange >= 4 && iseBits(colorCount, colorRange) > colorBits) colorRange--;
    if (colorRange < 4) FNF_ASTC_ERROR

    int m[64], t[64];
    int colors[18];
    decodeIse(d, colorStart, colorCount, colorRange, m, t);
    for (int i = 0; i < colorCount; i++) colors[i] = unquantizeColor(m[i], t[i], colorRange);

    int e0[4][4], e1[4][4];
    bool valid[4];
    int offset = 0;
    for (int i = 0; i < parts; i++)
    {
      valid[i] = endpoints(cem[i], colors + offset, e0[i], e1[i]);
      offset += ((cem[i] >> 2) + 1) * 2;
    }

    // Weights are stored bit-reversed, starting from the top of the block.
    uint8_t reversed[16];
    for (int i = 0; i < 16; i++)
    {
      int b = d[15 - i], o = 0;
      for (int j = 0; j < 8; j++) o |= ((b >> j) & 1) << (7 - j);
      reversed[i] = o;
    }

    int weights[64];
    decodeIse(reversed, 0, weightCount, weightRange, m, t);
    for (int i = 0; i < weightCount; i++) weights[i] = unquantizeWeight(m[i], t[i], weightRange);

    int ds = (1024 + bw / 2) / (bw - 1);
    int dt = (1024 + bh / 2) / (bh - 1);

    for (int y = 0; y < bh; y++)
    {
      for (int x = 0; x < bw; x++)
      {
        int gs = (ds * x * (W - 1) + 32) >> 6;
        int gt = (dt * y * (H - 1) + 32) >> 6;
        int fs = gs & 0xF, ft = gt & 0xF;
        int v0 = (gs >> 4) + (gt >> 4) * W;
        int w11 = (fs * ft + 8) >> 4;
        int w10 = ft - w11;
        int w01 = fs - w11;
        int w00 = 16 - fs - ft + w11;

        int plane[2] = {0, 0};
        for (int p = 0; p < planes; p++)
        {
          int sum = 8 + weights[v0 * planes + p] * w00;
          if (w01) sum += weights[(v0 + 1) * planes + p] * w01;
          if (w10) sum += weights[(v0 + W) * planes + p] * w10;
          if (w11) sum += weights[(v0 + W + 1) * planes + p] * w11;
          plane[p] = sum >> 4;
        }

        int part = parts == 1 ? 0 : selectPartition(seed, x, y, parts, bw * bh < 31);
        uint8_t* px = out + y * stride + x * 4;

        if (!valid[part])
        {
          px[0] = 255;
          px[1] = 0;
          px[2] = 255;
          px[3] = 255;
          continue;
        }

        for (int c = 0; c < 4; c++)
        {
          int w = (dual && c == ccs) ? plane[1] : plane[0];
          int c0 = e0[part][c] * 257, c1 = e1[part][c] * 257;
          px[c] = ((c0 * (64 - w) + c1 * w + 32) >> 6) >> 8;
        }
      }
    }
#undef FNF_ASTC_ERROR
  }

  // Decodes a whole row of blocks into a buffer `blocksX * bw` pixels wide and `bh` pixels tall.
  static inline void decodeRow(const uint8_t* blocks, int blocksX, int bw, int bh, uint8_t* out)
  {
    int stride = blocksX * bw * 4;
    for (int i = 0; i < blocksX; i++) decodeBlock(blocks + i * 16, bw, bh, out + i * bw * 4, stride);
  }
}

// Decodes `blocks` (blocksX * blocksY blocks of 16 bytes, row by row) into `out`, a `width * height * 4` RGBA buffer.
// The caller must make sure `blocks` holds enough data. Returns false for block sizes this decoder doesn't handle.
inline bool FNF_Astc_Decode(const unsigned char* blocks, int width, int height, int blockW, int blockH, unsigned char* out)
{
  if (blockW < 4 || blockW > 12 || blockH < 4 || blockH > 12 || width <= 0 || height <= 0) return false;

  int blocksX = (width + blockW - 1) / blockW;
  int blocksY = (height + blockH - 1) / blockH;
  std::vector<uint8_t> row((size_t) blocksX * blockW * blockH * 4);

  for (int by = 0; by < blocksY; by++)
  {
    fnfastc::decodeRow(blocks + (size_t) by * blocksX * 16, blocksX, blockW, blockH, row.data());

    int rows = height - by * blockH;
    if (rows > blockH) rows = blockH;
    for (int y = 0; y < rows; y++)
      memcpy(out + ((size_t) (by * blockH + y) * width) * 4, row.data() + (size_t) y * blocksX * blockW * 4, (size_t) width * 4);
  }

  return true;
}
