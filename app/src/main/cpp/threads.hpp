#pragma once
#include <algorithm>
#include <cstdint>

struct ThreadPlan {
  int budget, decode, filter, encode;
};

// Limit the parallelism of independent FFmpeg stages. Each stage also needs
// a calling thread; with 1 or 2 CPUs the stages execute synchronously.
inline ThreadPlan threadPlan(int cores, int requested, bool hwDecode, bool hwEncode, int width,
                             int height, bool abi32) {
  int budget = std::clamp(cores, 1, 16);
  if (requested > 0) {
    budget = std::min(budget, requested);
  }
  if (abi32 && static_cast<int64_t>(width) * height > 1920 * 1080) {
    budget = std::min(budget, 4);
  }
  if (budget < 3) {
    return {budget, 1, budget, 1};
  }
  int decode = hwDecode ? 1 : std::max(1, std::min(8, budget * 2 / 5));
  int encode = hwEncode ? 1 : std::max(1, std::min(8, (budget - decode) / 2));
  return {budget, decode, std::max(1, budget - decode - encode), encode};
}
