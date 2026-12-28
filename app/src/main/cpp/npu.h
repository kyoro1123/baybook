// Which NPU this phone has, asked of Qualcomm's own library.
#pragma once

#include <dlfcn.h>

#include <cstdint>

// The generation, as Qualcomm counts them, of an NPU we ship a program for: 73 (Snapdragon
// 8 Gen 2) to 81 (8 Elite Gen 5); 0 for any other phone. ggml itself refuses no chip: it runs
// 73's program on an older one and fails later, when there is no way back to the CPU.
inline int npu_generation() {
    void * lib = dlopen("libcdsprpc.so", RTLD_NOW);
    if (lib == nullptr) return 0;
    using control_fn = int (*)(uint32_t, void *, uint32_t);
    auto control = reinterpret_cast<control_fn>(dlsym(lib, "remote_handle_control"));
    // remote.h's remote_dsp_capability: the compute DSP, its architecture, and the answer.
    struct { uint32_t domain, attribute, value; } query = {/*CDSP_DOMAIN_ID*/ 3, /*ARCH_VER*/ 6, 0};
    const bool answered = control != nullptr && control(/*DSPRPC_GET_DSP_INFO*/ 2, &query, sizeof(query)) == 0;
    dlclose(lib);
    const int generation = static_cast<int>((query.value >> 4 & 0xf) * 10 + (query.value & 0xf));  // 0x81 is 81
    return answered && generation >= 73 && generation <= 81 ? generation : 0;
}
