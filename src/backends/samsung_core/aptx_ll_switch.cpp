// SPDX-License-Identifier: GPL-2.0-only
#ifndef AHALLE_HAL_ONLY
#include "aptx_ll_switch.h"
#include "table.h"
extern "C" __attribute__((visibility("hidden"))) void ahalle_anchor();
extern "C" __attribute__((visibility("hidden"))) bool tramp_ll_msg_send(void *, void *);
namespace {
uintptr_t base() { return (uintptr_t)&ahalle_anchor - 0x2000000; }
void *create_alarm() {
    return ((void *(*)(const char *, bool))(base() + ahalle_table.alarm_new))("ahalle.ll.codec-switch", false);
}
void schedule(void *alarm, uint64_t ms, void (*callback)(void *), void *context) {
    ((void (*)(void *, uint64_t, void (*)(void *), void *, void *, bool))(base() + ahalle_table.alarm_set))(
        alarm, ms, callback, context, nullptr, true);
}
void release(void *buffer) { ((void (*)(void *)) * (uintptr_t *)(base() + ahalle_table.free_got))(buffer); }
// Constant initialization: no C++ runtime / guard / global constructors.
ahalle::ll::SwitchGate gate;
} // namespace
extern "C" bool ahalle_ll_msg_send(void *ccb, void *buffer) {
    gate.bind({create_alarm, schedule, tramp_ll_msg_send, release});
    return gate.send(ccb, buffer);
}
#endif
