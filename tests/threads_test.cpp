#include "../app/src/main/cpp/threads.hpp"

#include <cassert>
#include <vector>

#include "../app/src/main/cpp/row_pool.hpp"

int main() {
  for (int cores = 1; cores <= 64; ++cores) {
    for (int cap : {0, 1, 2, 4, 8, 16}) {
      for (bool hd : {false, true}) {
        for (bool he : {false, true}) {
          auto p = threadPlan(cores, cap, hd, he, 1280, 720, false);
          assert(p.budget >= 1 && p.budget <= cores && p.budget <= 16);
          assert(cap == 0 || p.budget <= cap);
          assert(p.decode >= 1 && p.filter >= 1 && p.encode >= 1);
          assert(p.budget < 3 || p.decode + p.filter + p.encode <= p.budget);
          assert(!hd || p.decode == 1);
          assert(!he || p.encode == 1);
        }
      }
    }
  }
  assert(threadPlan(16, 0, false, false, 3840, 2160, true).budget == 4);
  for (int n : {1, 2, 4, 8}) {
    RowPool pool(n);
    for (int iter = 0; iter < 100; ++iter) {
      std::vector<int> rows(719, 0);
      pool.run([&](int i, int count) {
        for (int y = 719 * i / count; y < 719 * (i + 1) / count; ++y) {
          rows[y]++;
        }
      });
      for (int x : rows) {
        assert(x == 1);
      }
    }
  }
}
