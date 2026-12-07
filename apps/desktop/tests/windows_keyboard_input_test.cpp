#include <Windows.h>

#include <iostream>

#include "platform/windows/input/windows_keyboard_input.h"

namespace {

bool Expect(bool condition, const char* message) {
  if (condition) return true;
  std::cerr << "FAIL: " << message << '\n';
  return false;
}

}  // namespace

int main() {
  bool ok = true;

  for (int side_vk :
       {VK_LSHIFT, VK_RSHIFT, VK_LCONTROL, VK_RCONTROL, VK_LMENU, VK_RMENU,
        VK_LWIN, VK_RWIN}) {
    const INPUT down = crossdesk::BuildWindowsKeyboardInput(side_vk, true, 0, false);
    const INPUT up = crossdesk::BuildWindowsKeyboardInput(side_vk, false, 0, false);
    ok &= Expect(down.type == INPUT_KEYBOARD && down.ki.wVk == side_vk &&
                     (down.ki.dwFlags & KEYEVENTF_SCANCODE) == 0 &&
                     (down.ki.dwFlags & KEYEVENTF_KEYUP) == 0,
                 "side-specific modifier key-down should preserve wVk");
    ok &= Expect(up.ki.wVk == side_vk &&
                     (up.ki.dwFlags & KEYEVENTF_KEYUP) != 0,
                 "side-specific modifier key-up should preserve wVk and KEYUP");
  }

  const INPUT numlock = crossdesk::BuildWindowsKeyboardInput(VK_NUMLOCK, true, 0, false);
  ok &= Expect(numlock.ki.wVk == VK_NUMLOCK && numlock.ki.wScan == 0x45 &&
                   (numlock.ki.dwFlags & KEYEVENTF_EXTENDEDKEY) != 0,
               "NumLock must inject logical VK with extended scan metadata");

  const INPUT packet = crossdesk::BuildWindowsKeyboardInput(VK_PACKET, true, 0x4E2D, false);
  ok &= Expect(packet.ki.wVk == 0 && packet.ki.wScan == 0x4E2D &&
                   (packet.ki.dwFlags & KEYEVENTF_UNICODE) != 0,
               "VK_PACKET must preserve UTF-16 code unit with KEYEVENTF_UNICODE");

  return ok ? 0 : 1;
}
