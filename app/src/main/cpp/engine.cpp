#include <fcntl.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdio>
#include <functional>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
extern "C" {
#include <libavcodec/avcodec.h>
#include <libavfilter/buffersink.h>
#include <libavfilter/buffersrc.h>
#include <libavformat/avformat.h>
#include <libavutil/cpu.h>
#include <libavutil/display.h>
#include <libavutil/opt.h>
#include <libavutil/pixdesc.h>
}
#ifdef __ANDROID__
#include <jni.h>
#endif
#include "effects.hpp"
#include "scale.hpp"
#include "threads.hpp"
using std::atomic;
using std::bad_alloc;
using std::clamp;
using std::exception;
using std::function;
using std::isfinite;
using std::lround;
using std::make_unique;
using std::max;
using std::min;
using std::round;
using std::runtime_error;
using std::string;
using std::swap;
using std::to_string;
using std::unique_ptr;
using std::vector;
static atomic<bool> cancelled{false};
static void check(int code, string step) {
  if (code >= 0) {
    return;
  }
  char msg[256];
  av_strerror(code, msg, sizeof(msg));
  throw runtime_error(step + " — " + msg);
}
static void active() {
  if (cancelled.load()) {
    throw runtime_error("Anulowano");
  }
}
static string cpu() {
#ifdef PT_SCALAR_TEST
  return "CPU scalar flags=" + to_string(av_get_cpu_flags());
#elif defined(__arm__) || defined(__aarch64__)
  return av_get_cpu_flags() & AV_CPU_FLAG_NEON ? "NEON" : "ARM";
#else
  return "x86";
#endif
}
using FindHardware = function<string(bool, bool, int, int, double, int)>;
struct Session {
  AVFormatContext *in = nullptr, *out = nullptr;
  AVPacket *pkt = av_packet_alloc();
  ~Session() {
    av_packet_free(&pkt);
    avformat_close_input(&in);
    if (out) {
      avio_closep(&out->pb);
      avformat_free_context(out);
    }
  }
};
struct Track {
  AVCodecContext *dec = nullptr, *enc = nullptr;
  AVStream *src = nullptr, *dst = nullptr;
  AVFilterGraph *graph = nullptr;
  AVFilterContext *source = nullptr, *sink = nullptr;
  AVFrame *raw = av_frame_alloc(), *filtered = av_frame_alloc();
  AVPacket *packet = av_packet_alloc();
  AVFormatContext *out = nullptr;
  string transform, selected;
  int64_t last = AV_NOPTS_VALUE, origin = 0;
  int64_t frames = 0, packets = 0;
  int effect = 0;
  bool video = false, wantGpu = false, usedGpu = false;
  unique_ptr<Scaler> gpu;
  ThreadPlan plan{1, 1, 1, 1};
  unique_ptr<RowPool> rows;
  ~Track() {
    avcodec_free_context(&dec);
    avcodec_free_context(&enc);
    avfilter_graph_free(&graph);
    av_frame_free(&raw);
    av_frame_free(&filtered);
    av_packet_free(&packet);
  }
  void open(Session &s, int idx, string codec, int limit, int kbps, bool hw, bool vk,
            const FindHardware &find, int requested) {
    if (!packet || !raw || !filtered) {
      throw bad_alloc();
    }
    src = s.in->streams[idx];
    out = s.out;
    auto p = src->codecpar;
    video = p->codec_type == AVMEDIA_TYPE_VIDEO;
    origin = s.in->start_time == AV_NOPTS_VALUE ? 0 : s.in->start_time;
    if (video && (p->color_trc == AVCOL_TRC_SMPTE2084 || p->color_trc == AVCOL_TRC_ARIB_STD_B67)) {
      throw runtime_error("HDR nie jest obsługiwany");
    }
    const AVCodec *decoder = avcodec_find_decoder(p->codec_id);
    auto fps = av_q2d(av_guess_frame_rate(s.in, src, nullptr));
    if (!isfinite(fps) || fps <= 0) {
      fps = 30;
    }
    bool hardwareDecode =
        video && hw && (p->codec_id == AV_CODEC_ID_H264 || p->codec_id == AV_CODEC_ID_HEVC) &&
        !find(p->codec_id == AV_CODEC_ID_HEVC, false, p->width, p->height, fps, 0).empty();
    if (hardwareDecode) {
      decoder = avcodec_find_decoder_by_name(p->codec_id == AV_CODEC_ID_H264 ? "h264_mediacodec"
                                                                             : "hevc_mediacodec");
    }
    if (!decoder) {
      throw runtime_error(video ? "Brak dekodera obrazu" : "Brak dekodera audio");
    }
    dec = avcodec_alloc_context3(decoder);
    if (!dec) {
      throw bad_alloc();
    }
    check(avcodec_parameters_to_context(dec, p), "Parametry");
    dec->pkt_timebase = src->time_base;
    if (video) {
      plan = threadPlan(av_cpu_count(), requested, hardwareDecode, codec != "mpeg4", p->width,
                        p->height, sizeof(void *) == 4);
    }
    dec->thread_count = plan.decode;
    if (hardwareDecode) {
      av_opt_set_int(dec->priv_data, "ndk_codec", 1, 0);
    }
    check(avcodec_open2(dec, decoder, nullptr), "Dekoder");
    auto encoder = avcodec_find_encoder_by_name(codec.c_str());
    if (!encoder) {
      throw runtime_error("Brak kodera " + codec);
    }
    enc = avcodec_alloc_context3(encoder);
    dst = avformat_new_stream(out, nullptr);
    if (!enc || !dst) {
      throw bad_alloc();
    }
    enc->flags |= AV_CODEC_FLAG_GLOBAL_HEADER;
    enc->thread_count = plan.encode;
    if (video) {
      double aspect = av_q2d(av_guess_sample_aspect_ratio(s.in, src, nullptr));
      if (!isfinite(aspect) || aspect <= 0) {
        aspect = 1;
      }
      double w = dec->width * aspect, h = dec->height;
#if LIBAVCODEC_VERSION_MAJOR >= 61
      auto sd = av_packet_side_data_get(p->coded_side_data, p->nb_coded_side_data,
                                        AV_PKT_DATA_DISPLAYMATRIX);
      auto matrix = sd && sd->size >= 36 ? sd->data : nullptr;
#else
      auto matrix = av_stream_get_side_data(src, AV_PKT_DATA_DISPLAYMATRIX, nullptr);
#endif
      if (matrix) {
        double angle = av_display_rotation_get(reinterpret_cast<const int32_t *>(matrix));
        if (isfinite(angle)) {
          int rot = (static_cast<int>(lround(angle / 90)) + 4) % 4;
          if (rot % 2) {
            swap(w, h);
          }
          if (rot == 1) {
            transform = "transpose=cclock,";
          }
          if (rot == 3) {
            transform = "transpose=clock,";
          }
          if (rot == 2) {
            transform = "hflip,vflip,";
          }
        }
      }
      double ratio = min(1., limit / max(w, h));
      enc->width = max(2, 2 * static_cast<int>(round(w * ratio / 2)));
      enc->height = max(2, 2 * static_cast<int>(round(h * ratio / 2)));
      enc->sample_aspect_ratio = {1, 1};
      enc->framerate = av_guess_frame_rate(s.in, src, nullptr);
      if (enc->framerate.num <= 0) {
        enc->framerate = {30, 1};
      }
      enc->time_base = {1, 30000};
      enc->bit_rate = kbps * 1000;
      enc->gop_size = 60;
      enc->max_b_frames = 0;
      enc->pix_fmt = codec == "mpeg4" ? AV_PIX_FMT_YUV420P : AV_PIX_FMT_NV12;
      if (codec != "mpeg4") {
        auto name = find(codec == "hevc_mediacodec", true, enc->width, enc->height,
                         av_q2d(enc->framerate), kbps * 1000);
        if (name.empty()) {
          throw runtime_error("Brak zgodnego sprzętowego kodera " + codec);
        }
        check(av_opt_set(enc->priv_data, "codec_name", name.c_str(), 0), "MediaCodec name");
        check(av_opt_set_int(enc->priv_data, "ndk_codec", 1, 0), "MediaCodec NDK");
        selected = name;
      }
      wantGpu = vk && transform.empty() && (dec->width != enc->width || dec->height != enc->height);
    } else {
      enc->sample_rate = 48000;
      enc->sample_fmt = codec == "aac"          ? AV_SAMPLE_FMT_FLTP
                        : codec == "libmp3lame" ? AV_SAMPLE_FMT_S16P
                                                : AV_SAMPLE_FMT_S16;
      enc->time_base = {1, 48000};
      enc->bit_rate = codec == "libmp3lame" ? 192000 : codec == "aac" ? 128000 : 0;
      av_channel_layout_default(&enc->ch_layout, 2);
    }
    check(avcodec_open2(enc, encoder, nullptr), "Koder " + string(encoder->name));
    check(avcodec_parameters_from_context(dst->codecpar, enc), "Strumień");
    dst->time_base = enc->time_base;
    if (video) {
      dst->avg_frame_rate = enc->framerate;
    }
  }
  void filters(AVFrame *f) {
    graph = avfilter_graph_alloc();
    if (!graph) {
      throw bad_alloc();
    }
    graph->nb_threads = plan.filter;
    char args[512];
    string chain;
    auto t = src->time_base;
    if (video) {
      snprintf(args, sizeof(args), "video_size=%dx%d:pix_fmt=%d:time_base=%d/%d:pixel_aspect=1/1",
               f->width, f->height, f->format, t.num, t.den);
      chain = transform + "scale=" + to_string(enc->width) + ":" + to_string(enc->height) +
              ":flags=bicubic,setsar=1,format=" + av_get_pix_fmt_name(enc->pix_fmt);
    } else {
      if (f->ch_layout.order == AV_CHANNEL_ORDER_UNSPEC) {
        int channels = f->ch_layout.nb_channels;
        av_channel_layout_uninit(&f->ch_layout);
        av_channel_layout_default(&f->ch_layout, channels);
      }
      char layout[128];
      check(av_channel_layout_describe(&f->ch_layout, layout, sizeof(layout)), "Kanały");
      snprintf(args, sizeof(args), "sample_rate=%d:sample_fmt=%s:time_base=%d/%d:channel_layout=%s",
               f->sample_rate, av_get_sample_fmt_name(static_cast<AVSampleFormat>(f->format)),
               t.num, t.den, layout);
      chain =
          "aresample=48000,aformat=sample_fmts=" + string(av_get_sample_fmt_name(enc->sample_fmt)) +
          ":channel_layouts=stereo";
    }
    check(avfilter_graph_create_filter(&source, avfilter_get_by_name(video ? "buffer" : "abuffer"),
                                       "source", args, nullptr, graph),
          "Źródło");
    check(avfilter_graph_create_filter(&sink,
                                       avfilter_get_by_name(video ? "buffersink" : "abuffersink"),
                                       "sink", nullptr, nullptr, graph),
          "Cel");
    auto ins = avfilter_inout_alloc(), outs = avfilter_inout_alloc();
    if (!ins || !outs) {
      avfilter_inout_free(&ins);
      avfilter_inout_free(&outs);
      throw bad_alloc();
    }
    ins->name = av_strdup("out");
    ins->filter_ctx = sink;
    outs->name = av_strdup("in");
    outs->filter_ctx = source;
    int ret = avfilter_graph_parse_ptr(graph, chain.c_str(), &ins, &outs, nullptr);
    avfilter_inout_free(&ins);
    avfilter_inout_free(&outs);
    check(ret, "Filtr " + chain);
    check(avfilter_graph_config(graph, nullptr), "Konfiguracja filtrów");
    if (!video && enc->frame_size > 0) {
      av_buffersink_set_frame_size(sink, enc->frame_size);
    }
  }
  void encode(AVFrame *f) {
    if (f) {
      if (video && effect) {
        if (!rows && plan.filter > 1 && static_cast<int64_t>(f->width) * f->height >= 640 * 360) {
          rows = make_unique<RowPool>(plan.filter);
        }
        applyEffect(f, effect, rows.get());
      }
      auto pts = f->pts;
      auto delta =
          video ? av_rescale_q(1, av_inv_q(enc->framerate), enc->time_base) : f->nb_samples;
      if (pts == AV_NOPTS_VALUE) {
        pts = last == AV_NOPTS_VALUE ? 0 : last + delta;
      }
      if (last != AV_NOPTS_VALUE && pts <= last) {
        pts = last + 1;
      }
      f->pts = last = pts;
      f->pict_type = AV_PICTURE_TYPE_NONE;
      ++frames;
    }
    check(avcodec_send_frame(enc, f), "Kodowanie");
    while (true) {
      active();
      int ret = avcodec_receive_packet(enc, packet);
      if (ret == AVERROR(EAGAIN) || ret == AVERROR_EOF) {
        break;
      }
      check(ret, "Odbiór pakietu");
      if (video && packet->duration <= 0) {
        packet->duration = av_rescale_q(1, av_inv_q(enc->framerate), enc->time_base);
      }
      av_packet_rescale_ts(packet, enc->time_base, dst->time_base);
      packet->stream_index = dst->index;
      check(av_interleaved_write_frame(out, packet), "Zapis filmu");
      ++packets;
    }
  }
  void feed(AVFrame *f) {
    if (f) {
      f->pts = f->best_effort_timestamp;
      if (f->pts != AV_NOPTS_VALUE) {
        f->pts -= av_rescale_q(origin, AV_TIME_BASE_Q, src->time_base);
      }
      if (wantGpu && !graph && (f->format == AV_PIX_FMT_YUV420P || f->format == AV_PIX_FMT_NV12)) {
        if (!gpu) {
          gpu = make_unique<Scaler>();
        }
        if (gpu->scale(f, filtered, enc->width, enc->height, enc->pix_fmt)) {
          usedGpu = true;
          filtered->pts = av_rescale_q_rnd(f->pts, src->time_base, enc->time_base,
                                           AVRounding(AV_ROUND_NEAR_INF | AV_ROUND_PASS_MINMAX));
          encode(filtered);
          av_frame_unref(filtered);
          return;
        }
        gpu.reset();
      }
      if (!graph) {
        filters(f);
      }
    }
    if (!graph) {
      return;
    }
    check(av_buffersrc_add_frame_flags(source, f, AV_BUFFERSRC_FLAG_KEEP_REF), "Wejście filtra");
    for (;;) {
      int ret = av_buffersink_get_frame(sink, filtered);
      if (ret == AVERROR(EAGAIN) || ret == AVERROR_EOF) {
        break;
      }
      check(ret, "Filtrowanie");
      filtered->pts =
          av_rescale_q_rnd(filtered->pts, av_buffersink_get_time_base(sink), enc->time_base,
                           AVRounding(AV_ROUND_NEAR_INF | AV_ROUND_PASS_MINMAX));
      encode(filtered);
      av_frame_unref(filtered);
    }
  }
  void decode(AVPacket *pkt) {
    check(avcodec_send_packet(dec, pkt), "Dane wejściowe");
    for (;;) {
      active();
      int ret = avcodec_receive_frame(dec, raw);
      if (ret == AVERROR(EAGAIN) || ret == AVERROR_EOF) {
        break;
      }
      check(ret, "Dekodowanie");
      feed(raw);
      av_frame_unref(raw);
    }
    if (!pkt) {
      feed(nullptr);
      encode(nullptr);
    }
  }
};
using Notify = function<void(int, string)>;
static string run(int fd, const char *path, string codec, int limit, int kbps, bool hw, bool vk,
                  int container, int effect, int audioMode, int requested, Notify notify,
                  const FindHardware &find) {
  Session s;
  if (!s.pkt) {
    throw bad_alloc();
  }
  AVDictionary *opts = nullptr;
  av_dict_set_int(&opts, "fd", fd, 0);
  int status = avformat_open_input(&s.in, "fd:", nullptr, &opts);
  av_dict_free(&opts);
  check(status, "Odczyt pliku");
  check(avformat_find_stream_info(s.in, nullptr), "Analiza");
  int v = av_find_best_stream(s.in, AVMEDIA_TYPE_VIDEO, -1, -1, nullptr, 0);
  check(v, "Brak wideo");
  int a = audioMode == 4 ? -1 : av_find_best_stream(s.in, AVMEDIA_TYPE_AUDIO, -1, -1, nullptr, 0);
  check(avformat_alloc_output_context2(&s.out, nullptr,
                                       container == 2   ? "matroska"
                                       : container == 1 ? "mov"
                                                        : "mp4",
                                       path),
        "MP4");
  Track video, audio;
  video.effect = effect;
  video.open(s, v, codec, limit, kbps, hw, vk, find, requested);
  if (a >= 0) {
    audio.open(s, a, vector<string>{"aac", "libmp3lame", "flac", "pcm_s16le"}[audioMode], 0, 0,
               false, false, find, 1);
  }
  check(avio_open(&s.out->pb, path, AVIO_FLAG_WRITE), "Plik wynikowy");
  check(avformat_write_header(s.out, nullptr), "Nagłówek");
  string route = cpu() + " · " + video.dec->codec->name + " → " +
                 (video.selected.empty() ? codec : video.selected) + " · CPU " +
                 to_string(video.plan.budget) + " (D" + to_string(video.dec->thread_count) + "/F" +
                 to_string(video.plan.filter) + "/E" + to_string(video.enc->thread_count) + ")";
  int previous = -1;
  while ((status = av_read_frame(s.in, s.pkt)) >= 0) {
    active();
    if (s.pkt->stream_index == v) {
      video.decode(s.pkt);
      int progress =
          s.in->duration > 0 && video.last >= 0
              ? static_cast<int>(clamp<int64_t>(
                    av_rescale(av_rescale_q(video.last, video.enc->time_base, AV_TIME_BASE_Q), 100,
                               s.in->duration),
                    0, 99))
              : 0;
      if (progress != previous) {
        notify(progress, route + (video.usedGpu ? " · Vulkan" : ""));
        previous = progress;
      }
    } else if (s.pkt->stream_index == a) {
      audio.decode(s.pkt);
    }
    av_packet_unref(s.pkt);
  }
  if (status != AVERROR_EOF) {
    check(status, "Odczyt");
  }
  video.decode(nullptr);
  if (a >= 0) {
    audio.decode(nullptr);
  }
  if (!video.packets || (a >= 0 && !audio.packets)) {
    throw runtime_error("Brak danych wyjściowych");
  }
  check(av_write_trailer(s.out), "Finalizacja filmu");
  check(avio_closep(&s.out->pb), "Zamknięcie pliku");
  return route + (video.usedGpu ? " · Vulkan" : "") + " · " + to_string(video.frames) + " kl.";
}
static string convert(int fd, const char *path, int mode, int size, int rate, bool vk,
                      int container, int effect, int audioMode, int requested, Notify notify,
                      const FindHardware &find) {
  string error;
  if (audioMode < 0 || audioMode > 4 || container < 0 || container > 2 ||
      (audioMode == 2 && container != 2) || (audioMode == 3 && container == 0)) {
    throw runtime_error("Kodek audio niezgodny z kontenerem");
  }
  if (mode < 0 || mode > 3) {
    throw runtime_error("Nieprawidłowy kodek");
  }
  const char *names[] = {"h264_mediacodec", "hevc_mediacodec", "mpeg4"};
  for (int i = 0; i < 3; ++i) {
    if ((mode == 1 && i != 0) || (mode == 2 && i != 1) || (mode == 3 && i != 2)) {
      continue;
    }
    string codec = names[i];
    for (int pass = 0; pass < (i == 2 ? 1 : 2); ++pass) {
      active();
      if (lseek(fd, 0, SEEK_SET) < 0) {
        throw runtime_error("Wybierz lokalny plik z dostępem swobodnym");
      }
      try {
        return run(fd, path, codec, size, rate, i != 2 && pass == 0, vk, container, effect,
                   audioMode, requested, notify, find);
      } catch (const exception &e) {
        error = e.what();
        fprintf(stderr, "%s: %s\n", codec.c_str(), e.what());
        unlink(path);
        active();
      }
    }
  }
  throw runtime_error(error);
}
#ifdef PT_TEST
int main(int argc, char **argv) {
  if (argc < 8 || argc > 10) {
    return 2;
  }
#ifdef PT_SCALAR_TEST
  // Force the scalar FFmpeg path before opening any codecs.
  av_force_cpu_flags(0);
  if (av_get_cpu_flags() != 0 || atoi(argv[3]) != 3 || atoi(argv[5]) != 0) {
    fprintf(stderr, "Scalar test requires CPU MPEG-4 and disabled Vulkan\n");
    return 2;
  }
#endif
  int fd = open(argv[1], O_RDONLY);
  if (fd < 0 || access(argv[2], F_OK) == 0) {
    return 3;
  }
  try {
    auto result = convert(
        fd, argv[2], atoi(argv[3]), atoi(argv[4]), 1800, atoi(argv[5]), atoi(argv[6]),
        atoi(argv[7]), argc >= 9 ? atoi(argv[8]) : 0, argc == 10 ? atoi(argv[9]) : 0,
        [](int, string) {}, [](bool, bool, int, int, double, int) { return string(); });
    puts(result.c_str());
  } catch (const exception &e) {
    fprintf(stderr, "%s\n", e.what());
    return 1;
  }
}
#else
extern "C" JNIEXPORT void JNICALL Java_dev_jorn_pocket_Native_reset(JNIEnv *, jobject) {
  cancelled = false;
}
extern "C" JNIEXPORT void JNICALL Java_dev_jorn_pocket_Native_stop(JNIEnv *, jobject) {
  cancelled = true;
}
extern "C" JNIEXPORT jstring JNICALL Java_dev_jorn_pocket_Native_convert(
    JNIEnv *env, jobject self, jint fd, jstring output, jint mode, jint size, jint bitrate,
    jboolean vk, jint container, jint effect, jint audioMode, jint requested) {
  auto path = env->GetStringUTFChars(output, nullptr);
  if (!path) {
    return nullptr;
  }
  auto method = env->GetMethodID(env->GetObjectClass(self), "progress", "(ILjava/lang/String;)V");
  auto hardware =
      env->GetMethodID(env->GetObjectClass(self), "hardware", "(ZZIIDI)Ljava/lang/String;");
  FindHardware find = [&](bool hevc, bool encode, int w, int h, double fps, int rate) {
    auto value = (jstring)env->CallObjectMethod(self, hardware, (jboolean)hevc, (jboolean)encode, w,
                                                h, fps, rate);
    if (env->ExceptionCheck() || !value) {
      throw runtime_error("MediaCodec capabilities");
    }
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) {
      env->DeleteLocalRef(value);
      throw bad_alloc();
    }
    string name = chars;
    env->ReleaseStringUTFChars(value, chars);
    env->DeleteLocalRef(value);
    return name;
  };
  string result;
  try {
    result = convert(
        fd, path, mode, size, bitrate, vk, container, effect, audioMode, requested,
        [&](int p, string msg) {
          auto text = env->NewStringUTF(msg.c_str());
          env->CallVoidMethod(self, method, p, text);
          env->DeleteLocalRef(text);
          if (env->ExceptionCheck()) {
            throw runtime_error("JNI");
          }
        },
        find);
  } catch (const exception &e) {
    if (!env->ExceptionCheck()) {
      env->ThrowNew(env->FindClass("java/io/IOException"), e.what());
    }
  }
  env->ReleaseStringUTFChars(output, path);
  if (env->ExceptionCheck()) {
    return nullptr;
  }
  return env->NewStringUTF(result.c_str());
}
#endif
