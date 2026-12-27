#pragma once
#include <condition_variable>
#include <cstdint>
#include <functional>
#include <mutex>
#include <thread>
#include <vector>

// Single submitting thread. Workers write independent rows; completion is
// synchronized before the frame is handed to FFmpeg.
class RowPool {
  int count, pending = 0;
  uint64_t generation = 0;
  bool stopped = false;
  std::mutex mutex;
  std::condition_variable start, done;
  std::function<void(int, int)> work;
  std::vector<std::thread> workers;
  void stop() {
    {
      std::lock_guard lock(mutex);
      stopped = true;
    }
    start.notify_all();
    for (auto &t : workers) {
      if (t.joinable()) {
        t.join();
      }
    }
  }

 public:
  explicit RowPool(int n) : count(n) {
    try {
      for (int i = 1; i < count; ++i) {
        workers.emplace_back([this, i] {
          uint64_t seen = 0;
          std::unique_lock lock(mutex);
          for (;;) {
            start.wait(lock, [&] { return stopped || generation != seen; });
            if (stopped) {
              return;
            }
            seen = generation;
            lock.unlock();
            work(i, count);
            lock.lock();
            if (--pending == 0) {
              done.notify_one();
            }
          }
        });
      }
    } catch (...) {
      stop();
      throw;
    }
  }
  ~RowPool() { stop(); }
  void run(std::function<void(int, int)> fn) {
    if (count == 1) {
      fn(0, 1);
      return;
    }
    {
      std::lock_guard lock(mutex);
      work = std::move(fn);
      pending = count - 1;
      ++generation;
    }
    start.notify_all();
    work(0, count);
    std::unique_lock lock(mutex);
    done.wait(lock, [&] { return pending == 0; });
    work = {};
  }
};
