#pragma once
#include <algorithm>
#include <cstdint>
#include <cstring>

#include "row_pool.hpp"
#if defined(__ARM_NEON) && !defined(PT_SCALAR_TEST)
#include <arm_neon.h>
#endif

// Limited-range 8-bit YUV. Process only visible pixels, never stride padding.
inline void effectRows(AVFrame* frame, int effect, int id, int count) {
  const bool semi = frame->format == AV_PIX_FMT_NV12;
  const int w = frame->width, h = frame->height;
  if (effect >= 3) {
    for (int y = h * id / count; y < h * (id + 1) / count; y++) {
      auto p = frame->data[0] + y * frame->linesize[0];
      int x = 0;
#if defined(__ARM_NEON) && !defined(PT_SCALAR_TEST)
      if (effect == 3) {
        for (; x + 16 <= w; x += 16) {
          vst1q_u8(p + x, vqsubq_u8(vdupq_n_u8(251), vld1q_u8(p + x)));
        }
      }
#endif
      for (; x < w; x++) {
        int luma = p[x];
        p[x] =
            effect == 3 ? std::max(0, 251 - luma) : std::clamp(126 + (luma - 126) * 5 / 4, 16, 235);
      }
    }
  }
  if (effect == 4) {
    return;
  }
  for (int plane = 1; plane <= (semi ? 1 : 2); ++plane) {
    for (int y = (h / 2) * id / count; y < (h / 2) * (id + 1) / count; y++) {
      auto row = frame->data[plane] + y * frame->linesize[plane];
      int n = semi ? w : w / 2;
      if (effect == 1) {
        std::memset(row, 128, n);
      } else if (effect == 2) {
        if (semi) {
          for (int x = 0; x < w; x += 2) {
            row[x] = 105;
            row[x + 1] = 149;
          }
        } else {
          std::memset(row, plane == 1 ? 105 : 149, n);
        }
      } else if (effect == 3) {
        int x = 0;
#if defined(__ARM_NEON) && !defined(PT_SCALAR_TEST)
        for (; x + 16 <= n; x += 16) {
          vst1q_u8(row + x, vqaddq_u8(vmvnq_u8(vld1q_u8(row + x)), vdupq_n_u8(1)));
        }
#endif
        for (; x < n; x++) {
          row[x] = std::min(255, 256 - row[x]);
        }
      }
    }
  }
}

inline void applyEffect(AVFrame* frame, int effect, RowPool* pool = nullptr) {
  if (!effect) {
    return;
  }
  if (av_frame_make_writable(frame) < 0) {
    throw std::bad_alloc();
  }
  if (pool) {
    pool->run([&](int i, int n) { effectRows(frame, effect, i, n); });
  } else {
    effectRows(frame, effect, 0, 1);
  }
}
