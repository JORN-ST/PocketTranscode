#pragma once
#include <vulkan/vulkan.h>

#include <cstring>
#include <vector>
// One coherent staging buffer per direction. Each plane is padded to 32-bit words.
class Scaler {
  VkInstance instance{};
  VkPhysicalDevice physical{};
  VkDevice device{};
  VkQueue queue{};
  VkDescriptorSetLayout desc{};
  VkPipelineLayout layout{};
  VkShaderModule shader{};
  VkPipeline pipeline{};
  VkCommandPool pool{};
  VkDescriptorPool descriptors{};
  VkCommandBuffer cmd{};
  struct Memory {
    VkBuffer buffer{};
    VkDeviceMemory allocation{};
    uint8_t *bytes{};
  } data[2];
  int iw = 0, ih = 0;
  static int stride(int n) { return (n + 3) & ~3; }
  static int offset(int w, int h, int i) {
    return i ? stride(w) * h + (i - 1) * stride(w / 2) * (h / 2) : 0;
  }
  static void ok(VkResult r) {
    if (r != VK_SUCCESS) {
      throw std::runtime_error("Vulkan");
    }
  }
  void allocate(Memory &m, int size) {
    VkBufferCreateInfo b{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
    b.size = size;
    b.usage = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
    ok(vkCreateBuffer(device, &b, nullptr, &m.buffer));
    VkMemoryRequirements req;
    vkGetBufferMemoryRequirements(device, m.buffer, &req);
    VkPhysicalDeviceMemoryProperties props;
    vkGetPhysicalDeviceMemoryProperties(physical, &props);
    auto flags = VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
    for (uint32_t i = 0; i < props.memoryTypeCount; ++i) {
      if (!(req.memoryTypeBits & (1u << i)) ||
          (props.memoryTypes[i].propertyFlags & flags) != flags) {
        continue;
      }
      VkMemoryAllocateInfo a{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
      a.allocationSize = req.size;
      a.memoryTypeIndex = i;
      ok(vkAllocateMemory(device, &a, nullptr, &m.allocation));
      ok(vkBindBufferMemory(device, m.buffer, m.allocation, 0));
      void *ptr = nullptr;
      ok(vkMapMemory(device, m.allocation, 0, VK_WHOLE_SIZE, 0, &ptr));
      m.bytes = static_cast<uint8_t *>(ptr);
      return;
    }
    throw std::runtime_error("Vulkan memory");
  }
  void init(int w, int h) {
    VkInstanceCreateInfo ci{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    ok(vkCreateInstance(&ci, nullptr, &instance));
    uint32_t count = 0;
    ok(vkEnumeratePhysicalDevices(instance, &count, nullptr));
    std::vector<VkPhysicalDevice> devices(count);
    ok(vkEnumeratePhysicalDevices(instance, &count, devices.data()));
    uint32_t q = 0;
    for (auto candidate : devices) {
      VkPhysicalDeviceProperties props{};
      vkGetPhysicalDeviceProperties(candidate, &props);
      if (props.deviceType == VK_PHYSICAL_DEVICE_TYPE_CPU) {
        continue;
      }
      uint32_t n = 0;
      vkGetPhysicalDeviceQueueFamilyProperties(candidate, &n, nullptr);
      std::vector<VkQueueFamilyProperties> families(n);
      vkGetPhysicalDeviceQueueFamilyProperties(candidate, &n, families.data());
      for (uint32_t i = 0; i < n; ++i) {
        if (families[i].queueFlags & VK_QUEUE_COMPUTE_BIT) {
          physical = candidate;
          q = i;
          break;
        }
      }
      if (physical) {
        break;
      }
    }
    if (!physical) {
      throw std::runtime_error("GPU compute unavailable");
    }
    float priority = 1;
    VkDeviceQueueCreateInfo qc{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    qc.queueFamilyIndex = q;
    qc.queueCount = 1;
    qc.pQueuePriorities = &priority;
    VkDeviceCreateInfo dc{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    dc.queueCreateInfoCount = 1;
    dc.pQueueCreateInfos = &qc;
    ok(vkCreateDevice(physical, &dc, nullptr, &device));
    vkGetDeviceQueue(device, q, 0, &queue);
    allocate(data[0], offset(iw, ih, 3));
    allocate(data[1], offset(w, h, 3));
    VkDescriptorSetLayoutBinding bindings[2]{};
    for (unsigned i = 0; i < 2; ++i) {
      bindings[i] = {i, VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, 1, VK_SHADER_STAGE_COMPUTE_BIT, nullptr};
    }
    VkDescriptorSetLayoutCreateInfo dl{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
    dl.bindingCount = 2;
    dl.pBindings = bindings;
    ok(vkCreateDescriptorSetLayout(device, &dl, nullptr, &desc));
    VkPushConstantRange range{VK_SHADER_STAGE_COMPUTE_BIT, 0, 24};
    VkPipelineLayoutCreateInfo pl{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
    pl.setLayoutCount = 1;
    pl.pSetLayouts = &desc;
    pl.pushConstantRangeCount = 1;
    pl.pPushConstantRanges = &range;
    ok(vkCreatePipelineLayout(device, &pl, nullptr, &layout));
    static const uint32_t code[] = {
#include "shader.inc"
    };
    VkShaderModuleCreateInfo sc{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
    sc.codeSize = sizeof(code);
    sc.pCode = code;
    ok(vkCreateShaderModule(device, &sc, nullptr, &shader));
    VkComputePipelineCreateInfo pc{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
    pc.layout = layout;
    pc.stage.sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
    pc.stage.stage = VK_SHADER_STAGE_COMPUTE_BIT;
    pc.stage.module = shader;
    pc.stage.pName = "main";
    ok(vkCreateComputePipelines(device, VK_NULL_HANDLE, 1, &pc, nullptr, &pipeline));
    VkDescriptorPoolSize ps{VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, 2};
    VkDescriptorPoolCreateInfo dp{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
    dp.maxSets = 1;
    dp.poolSizeCount = 1;
    dp.pPoolSizes = &ps;
    ok(vkCreateDescriptorPool(device, &dp, nullptr, &descriptors));
    VkDescriptorSetAllocateInfo da{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
    da.descriptorPool = descriptors;
    da.descriptorSetCount = 1;
    da.pSetLayouts = &desc;
    VkDescriptorSet ds;
    ok(vkAllocateDescriptorSets(device, &da, &ds));
    for (unsigned i = 0; i < 2; i++) {
      VkDescriptorBufferInfo bi{data[i].buffer, 0, VK_WHOLE_SIZE};
      VkWriteDescriptorSet write{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
      write.dstSet = ds;
      write.dstBinding = i;
      write.descriptorCount = 1;
      write.descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
      write.pBufferInfo = &bi;
      vkUpdateDescriptorSets(device, 1, &write, 0, nullptr);
    }
    VkCommandPoolCreateInfo cp{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
    cp.queueFamilyIndex = q;
    ok(vkCreateCommandPool(device, &cp, nullptr, &pool));
    VkCommandBufferAllocateInfo ca{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
    ca.commandPool = pool;
    ca.commandBufferCount = 1;
    ok(vkAllocateCommandBuffers(device, &ca, &cmd));
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    ok(vkBeginCommandBuffer(cmd, &begin));
    vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
    vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, layout, 0, 1, &ds, 0, nullptr);
    for (int i = 0; i < 3; i++) {
      int div = i ? 2 : 1;
      int args[] = {iw / div,           ih / div, w / div, h / div, offset(iw, ih, i) / 4,
                    offset(w, h, i) / 4};
      vkCmdPushConstants(cmd, layout, VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(args), args);
      vkCmdDispatch(cmd, (w / div + 31) / 32, (h / div + 7) / 8, 1);
    }
    VkMemoryBarrier bar{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
    bar.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT;
    bar.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
    vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_HOST_BIT, 0,
                         1, &bar, 0, nullptr, 0, nullptr);
    ok(vkEndCommandBuffer(cmd));
  }

 public:
  ~Scaler() {
    if (device) {
      vkDeviceWaitIdle(device);
      vkDestroyCommandPool(device, pool, nullptr);
      vkDestroyDescriptorPool(device, descriptors, nullptr);
      vkDestroyPipeline(device, pipeline, nullptr);
      vkDestroyShaderModule(device, shader, nullptr);
      vkDestroyPipelineLayout(device, layout, nullptr);
      vkDestroyDescriptorSetLayout(device, desc, nullptr);
      for (auto &m : data) {
        if (m.bytes) {
          vkUnmapMemory(device, m.allocation);
        }
        vkDestroyBuffer(device, m.buffer, nullptr);
        vkFreeMemory(device, m.allocation, nullptr);
      }
      vkDestroyDevice(device, nullptr);
    }
    if (instance) {
      vkDestroyInstance(instance, nullptr);
    }
  }
  bool scale(AVFrame *in, AVFrame *out, int w, int h, AVPixelFormat format) {
    if ((in->width | in->height) & 1 || in->width > 8192 || in->height > 8192) {
      return false;
    }
    try {
      if (!device) {
        iw = in->width;
        ih = in->height;
        init(w, h);
      }
      if (iw != in->width || ih != in->height) {
        return false;
      }
      for (int i = 0; i < 3; i++) {
        int dx = i ? iw / 2 : iw, dy = i ? ih / 2 : ih;
        for (int y = 0; y < dy; y++) {
          auto to = data[0].bytes + offset(iw, ih, i) + y * stride(dx);
          if (i && in->format == AV_PIX_FMT_NV12) {
            auto row = in->data[1] + y * in->linesize[1];
            for (int x = 0; x < dx; x++) {
              to[x] = row[2 * x + i - 1];
            }
          } else {
            memcpy(to, in->data[i] + y * in->linesize[i], dx);
          }
        }
      }
      VkSubmitInfo si{VK_STRUCTURE_TYPE_SUBMIT_INFO};
      si.commandBufferCount = 1;
      si.pCommandBuffers = &cmd;
      ok(vkQueueSubmit(queue, 1, &si, VK_NULL_HANDLE));
      ok(vkQueueWaitIdle(queue));
      out->format = format;
      out->width = w;
      out->height = h;
      if (av_frame_get_buffer(out, 32) < 0) {
        av_frame_unref(out);
        return false;
      }
      for (int i = 0; i < 3; i++) {
        int dx = i ? w / 2 : w, dy = i ? h / 2 : h;
        for (int y = 0; y < dy; y++) {
          auto from = data[1].bytes + offset(w, h, i) + y * stride(dx);
          if (i && format == AV_PIX_FMT_NV12) {
            auto row = out->data[1] + y * out->linesize[1];
            for (int x = 0; x < dx; x++) {
              row[2 * x + i - 1] = from[x];
            }
          } else {
            memcpy(out->data[i] + y * out->linesize[i], from, dx);
          }
        }
      }
      return true;
    } catch (const std::exception &) {
      return false;
    }
  }
};
