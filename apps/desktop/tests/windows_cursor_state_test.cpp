#include <Windows.h>

#include <iostream>

#include "cursor_presentation.h"
#include "platform/windows/input/windows_cursor_state.h"

namespace {

bool Expect(bool condition, const char* message) {
  if (condition) return true;
  std::cerr << "FAIL: " << message << '\n';
  return false;
}

}  // namespace

int main() {
  crossdesk::WindowsCursorState sampler;
  crossdesk::CursorState state{};

  CURSORINFO ibeam_embedded{};
  ibeam_embedded.cbSize = sizeof(ibeam_embedded);
  ibeam_embedded.flags = CURSOR_SHOWING;
  ibeam_embedded.hCursor = LoadCursorW(nullptr, IDC_IBEAM);
  sampler.Sample(ibeam_embedded, true, &state);

  bool ok = true;
  ok &= Expect(state.render_mode == crossdesk::CursorRenderMode::embedded,
               "embedded cursor should keep embedded render_mode");
  ok &= Expect(!state.visible,
               "embedded cursor should keep visible=false for legacy suppression");
  ok &= Expect(state.shape == crossdesk::RemoteCursorShape::text,
               "embedded IDC_IBEAM should preserve RemoteCursorShape::text");

  crossdesk::CursorPresentation presentation;
  presentation.Observe(state, 100);
  const auto resolved = presentation.Resolve(100, crossdesk::HostPlatform::Windows);
  ok &= Expect(crossdesk::CursorPresentation::SuppressCursor(state, resolved),
               "desktop presentation must still suppress embedded overlay");

  CURSORINFO hidden_cursor{};
  hidden_cursor.cbSize = sizeof(hidden_cursor);
  hidden_cursor.flags = 0;
  hidden_cursor.hCursor = LoadCursorW(nullptr, IDC_IBEAM);
  sampler.Sample(hidden_cursor, false, &state);
  ok &= Expect(state.render_mode == crossdesk::CursorRenderMode::hidden &&
                   !state.visible &&
                   state.shape == crossdesk::RemoteCursorShape::none,
               "hidden cursor must reset semantic shape to none");

  return ok ? 0 : 1;
}
