// Which NPU this phone has, asked of Qualcomm's own library.
#pragma once

#include <dlfcn.h>

#include <cstdint>

// The generations we ship a program for: Snapdragon 8 Gen 2 (73) to 8 Elite Gen 5 (81).
// ggml itself does not refuse an older chip, it runs 73's program there and fails later,
// when there is no way back to the CPU; so the question is asked before it is tried.
inline bool has_supported_npu() {
    void * lib = dlopen("libcdsprpc.so", RTLD_NOW);
    if (lib == nullptr) return false;
    using control_fn = int (*)(uint32_t, void *, uint32_t);
    auto control = reinterpret_cast<control_fn>(dlsym(lib, "remote_handle_control"));
    // remote.h's remote_dsp_capability: the compute DSP, its architecture, and the answer.
    struct { uint32_t domain, attribute, value; } query = {/*CDSP_DOMAIN_ID*/ 3, /*ARCH_VER*/ 6, 0};
    const bool answered = control != nullptr && control(/*DSPRPC_GET_DSP_INFO*/ 2, &query, sizeof(query)) == 0;
    dlclose(lib);
    const uint32_t generation = query.value & 0xff;  // 0x81 for 81
    return answered && generation >= 0x73 && generation <= 0x81;
}
