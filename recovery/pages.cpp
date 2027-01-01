/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#include "pages.h"

#include <math.h>

#include <algorithm>

namespace lineage_enhanced {

namespace {

// The size of the design.
constexpr float kWidth = 412;
constexpr float kHeight = 848;
constexpr float kMiddle = kWidth / 2;
// Everything above the line with the keys.
constexpr float kBottom = 706;

constexpr Color kBackground = 0x000000;
constexpr Color kInk = 0x042f35;
constexpr Color kCyan = 0xb9edf4;
constexpr Color kAccent = 0x9bd0d7;
constexpr Color kDim = 0xa5b7ba;
constexpr Color kWhite = 0xe6eff0;
constexpr Color kRed = 0xffb4ab;
constexpr Color kGreen = 0xa3eac4;
constexpr Color kYellow = 0xffd291;
constexpr Color kPlate = 0x172123;

struct NamedIcon {
  std::string_view name;
  std::string_view path;
};

// On 24 by 24 units.
constexpr NamedIcon kIcons[] = {
  { "expand", "M4 9V4h5m6 0h5v5m0 6v5h-5M9 20H4v-5" },
  { "collapse", "M9 4v5H4m16 0h-5V4m0 16v-5h5M4 15h5v5" },
  { "poweroff", "M12 2v9M7 5a9 9 0 1 0 10 0" },
  { "reboot", "M12 3v8 M6.6 5.5a8.5 8.5 0 1 0 10.8 0" },
  { "update", "M12 3v12m-5-5 5 5 5-5M4 15v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3" },
  { "trash",
    "M3.5 6h17M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M6 6l1 13a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-13"
    "M10 10.5v6m4-6v6" },
  { "tune",
    "M3 6h3m5 0h10M3 17h10m5 0h3M6 6a2.5 2.5 0 1 0 5 0 2.5 2.5 0 1 0-5 0"
    "M13 17a2.5 2.5 0 1 0 5 0 2.5 2.5 0 1 0-5 0" },
  { "right", "M9 6l6 6-6 6" },
  { "back", "M20 12H4m7-7-7 7 7 7" },
  { "up", "M5 13l7-7 7 7M12 6v13" },
  { "down", "M5 11l7 7 7-7M12 5v13" },
  { "enter", "M20 5v8H4m5-5-5 5 5 5" },
  { "usb",
    "M12 21V3m-3 3 3-3 3 3M12 16l-6-4V9m6 5 6-4V8M5 8a1 1 0 1 0 2 0 1 1 0 1 0-2 0M17 6h2v2h-2z"
    "M11 20a1 1 0 1 0 2 0 1 1 0 1 0-2 0" },
  { "folder", "M5 5h4l2.5 2.5H19a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2Z" },
  { "log", "M7 3h7l5 5v11a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2ZM14 3v6h5M9 13h6m-6 4h4" },
  { "terminal",
    "M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2ZM7 9l3 3-3 3m6 0h4" },
  { "close", "M6 6l12 12M6 18 18 6" },
  { "check", "M4 12l5 5L20 6" },
  { "warn", "M10.3 4a2 2 0 0 1 3.4 0l8 14a2 2 0 0 1-1.7 3H4a2 2 0 0 1-1.7-3zM12 9v5m0 3v.1" },
  { "slot", "M4 8l8-4 8 4-8 4zM4 12l8 4 8-4m-16 4 8 4 8-4" },
};

Color ToneColor(Tone tone, Color normal) {
  switch (tone) {
    case Tone::GOOD:
      return kGreen;
    case Tone::WARNING:
      return kYellow;
    case Tone::BAD:
      return kRed;
    default:
      return normal;
  }
}

}  // namespace

bool Pages::Load(std::string_view letters, std::string_view planet, std::string_view name) {
  const size_t end = name.find('\n');
  if (end == std::string_view::npos) return false;
  name_ = Path(name.substr(0, end));
  enhanced_ = Path(name.substr(end + 1));
  return !name_.empty() && !enhanced_.empty() && letters_.Load(letters) && planet_.Load(planet);
}

void Pages::SetSize(int width, int height) {
  const float scale = std::min(width / kWidth, height / kHeight);
  matrix_ = {
    scale, 0, 0, scale, roundf((width - kWidth * scale) / 2), roundf((height - kHeight * scale) / 2)
  };
}

int Pages::RowDistance() const {
  return lroundf(73 * scale());
}

size_t Pages::VisibleRows(const Page& page) const {
  return Arrange(page).visible;
}

float Pages::ArrangeHeading(const Page& page, float y, Layout* layout) const {
  constexpr float kTitleWidth = 364;
  layout->title_size = 29;
  while (layout->title_size > 24 &&
         letters_.Width(Font::TITLE, page.title, layout->title_size, -.6f) > kTitleWidth) {
    layout->title_size--;
  }
  layout->title = letters_.Balance(Font::TITLE, page.title, layout->title_size, kTitleWidth);
  layout->title_y = y;
  y += std::max<int>(0, layout->title.size() - 1) * (layout->title_size + 5);
  layout->text.clear();
  for (const std::string& text : page.text) {
    for (std::string& line : letters_.Balance(Font::TEXT, text, 16, 352)) {
      layout->text.push_back(std::move(line));
    }
  }
  layout->text_y = y + 36;
  return layout->text.empty() ? y : layout->text_y + (layout->text.size() - 1) * 24;
}

Pages::Layout Pages::Arrange(const Page& page) const {
  Layout layout;
  const size_t count = page.rows.size();
  const auto fit = [&layout](float bottom) -> size_t {
    return std::max(1.f,
                    floorf((bottom - layout.rows_y - layout.row_height) / layout.row_distance) + 1);
  };
  switch (page.type) {
    case Page::HOME:
      if (!page.log.empty()) {
        layout.planet_y = 125;
        layout.planet_scale = .62f;
        layout.title_y = 228;
        layout.title_size = 30;
        layout.title = { page.title };
        layout.log_y = page.expanded ? 74 : 250;
        layout.log_height = 370 - layout.log_y;
      } else {
        layout.planet_y = 149;
        layout.planet_scale = .81f;
      }
      layout.rows_y = 384;
      layout.visible = std::min(count, fit(kBottom));
      break;
    case Page::FASTBOOT:
      layout.planet_y = 133;
      layout.planet_scale = .67f;
      layout.rows_y = 392;
      layout.visible = std::min(count, fit(kBottom));
      break;
    case Page::LOG: {
      // There is one row at most, so there is more space than in the design.
      constexpr float kMore = 43;
      layout.planet_y = 145;
      layout.planet_scale = .76f;
      layout.title_y = 228 + kMore;
      layout.title_size = 30;
      layout.title = { page.title };
      layout.text_y = 259 + kMore;
      layout.text = page.text;
      layout.rows_y = 560 + kMore;
      layout.visible = std::min(count, fit(kBottom));
      layout.log_y = page.expanded ? 74 : 284 + kMore;
      layout.log_height = (count > 0 ? 542 + kMore : 627 + kMore) - layout.log_y;
      break;
    }
    case Page::MENU: {
      // With less space the planet gets smaller, and then goes.
      struct Style {
        float planet_y, planet_scale, title_y, distance;
      };
      static constexpr Style kStyles[] = {
        { 151, .76f, 290, 73 }, { 122, .5f, 222, 73 }, { 110, .42f, 198, 73 },
        { 110, .42f, 198, 60 }, { 0, 0, 104, 60 },
      };
      for (const Style& style : kStyles) {
        layout.planet_y = style.planet_y;
        layout.planet_scale = style.planet_scale;
        layout.row_distance = style.distance;
        layout.row_height = style.distance - 6;
        layout.rows_y = ArrangeHeading(page, style.title_y, &layout) + 40;
        // Short menus start at the same height.
        if (&style == &kStyles[0]) {
          layout.rows_y = std::max(layout.rows_y, count < 4 ? 390.f : 370.f);
        }
        layout.visible = std::min(count, fit(kBottom));
        // A long list scrolls, but not without the planet: only a long text needs its space.
        if (layout.visible == count || (style.distance == 60 && layout.visible >= 5)) break;
      }
      break;
    }
    case Page::FILE:
      break;
    case Page::PROGRESS:
      // Lower than in the design, as there are no rows below.
      layout.planet_y = 274;
      layout.planet_scale = 1.09f;
      break;
  }
  return layout;
}

void Pages::Text(Font font, std::string_view text, float x, float y, float size, Color color,
                 Align align, float spacing) {
  canvas_->Text(letters_, font, text, x, y, size, color, align, spacing);
}

void Pages::Box(float x, float y, float width, float height, float radius, Color color) {
  canvas_->Fill(Path::RoundRect(x, y, width, height, radius), color);
}

void Pages::Icon(std::string_view name, float x, float y, Color color, float size) {
  for (const NamedIcon& icon : kIcons) {
    if (icon.name != name) continue;
    const Matrix before = canvas_->matrix;
    canvas_->matrix =
        before * Matrix::Translate(x - size / 2, y - size / 2) * Matrix::Scale(size / 24);
    canvas_->Stroke(Path(icon.path), 1.85f, color);
    canvas_->matrix = before;
  }
}

void Pages::Draw(Canvas& canvas, const Page& page) {
  canvas_ = &canvas;
  canvas.matrix = matrix_;
  canvas.Clear(kBackground);
  hits_.clear();

  const Layout layout = Arrange(page);
  if (layout.planet_scale > 0 && !page.expanded) {
    planet_.Draw(canvas, kMiddle, layout.planet_y, layout.planet_scale, page.orbit);
  }
  DrawHeader(page);
  switch (page.type) {
    case Page::HOME:
      DrawHome(page, layout);
      break;
    case Page::FASTBOOT:
      DrawFastboot(page);
      break;
    case Page::MENU:
      DrawHeading(page, layout);
      break;
    case Page::LOG:
      DrawHeading(page, layout);
      DrawLog(page, layout);
      break;
    case Page::FILE:
      DrawFile(page);
      break;
    case Page::PROGRESS:
      DrawProgress(page);
      break;
  }
  DrawRows(page, layout);
  if (!page.rows.empty() || page.type == Page::FILE) DrawKeys(page);
  canvas_ = nullptr;
}

int Pages::Find(int x, int y) const {
  const float dx = (x - matrix_.e) / matrix_.a;
  const float dy = (y - matrix_.f) / matrix_.a;
  for (const Hit& hit : hits_) {
    if (dx >= hit.x && dx < hit.x + hit.width && dy >= hit.y && dy < hit.y + hit.height) {
      return hit.target;
    }
  }
  return NOTHING;
}

void Pages::DrawHeader(const Page& page) {
  canvas_->Stroke(Path("M30 41Q46 28 62 41"), 2.1f, kAccent);
  struct Circle {
    float x, y, radius;
  };
  for (const auto& [x, y, radius] :
       { Circle{ 30, 41, 3.8f }, { 62, 41, 3.8f }, { 46, 34.5f, 7 } }) {
    const Path ring = Path::Ellipse(x, y, radius, radius);
    canvas_->Fill(ring, kBackground);
    canvas_->Stroke(ring, 2.1f, kAccent);
  }
  canvas_->Fill(Path::Ellipse(46, 34.5f, 3.05f, 3.05f), kAccent);

  Text(Font::TITLE, page.fastboot ? "FASTBOOTD" : "RECOVERY", 80, 43, 13,
       page.fastboot ? kYellow : kCyan, Align::LEFT, 2.3f);

  if (page.battery < 0) return;
  const int level = std::clamp(page.battery, 0, 100);
  const Color color = page.charging ? kGreen : level <= 15 ? kRed : kWhite;
  Text(Font::STRONG, std::to_string(level) + "%", 354, 43, 15, color, Align::RIGHT);
  canvas_->Stroke(Path::RoundRect(362, 31, 24, 13, 3.6f), 1.6f, color);
  if (level > 0) Box(364.5f, 33.5f, std::max(2.f, 19 * level / 100.f), 8, 1.5f, color);
  canvas_->Stroke(Path("M389 36v3"), 2, color);
}

void Pages::DrawHome(const Page& page, const Layout& layout) {
  if (!page.log.empty()) {
    DrawHeading(page, layout);
    DrawLog(page, layout);
    return;
  }
  canvas_->matrix = matrix_ * Matrix::Translate(85, 244);
  canvas_->Fill(name_, kWhite);
  canvas_->Fill(enhanced_, kAccent);
  canvas_->matrix = matrix_;
  std::string version = page.version;
  if (!page.release.empty()) version += " \u00b7 " + page.release;
  Text(Font::STRONG, version, kMiddle, 308, 13, kDim, Align::CENTER, 1.3f);

  // As wide as the names need it. The design is for "asteroids" and "Slot A".
  const std::string slot = page.slot.empty() ? "" : "Slot " + page.slot;
  const std::string device = letters_.Fit(Font::STRONG, page.device, 14, 200, false);
  const float device_width = std::max(120.f, letters_.Width(Font::STRONG, device, 14) + 58);
  const float slot_width = slot.empty() ? 0 : 96;
  const float gap = slot.empty() ? 0 : 8;
  const float left = kMiddle - (device_width + gap + slot_width) / 2;
  Box(left, 325, device_width, 32, 16, 0x142224);
  Icon("slot", left + 20, 341, kAccent, 17);
  Text(Font::STRONG, device, left + 40, 346, 14, kCyan);
  if (!slot.empty()) {
    Box(left + device_width + gap, 325, slot_width, 32, 16, 0x142224);
    Text(Font::STRONG, slot, left + device_width + gap + slot_width / 2, 346, 14, kCyan,
         Align::CENTER);
  }
  if (!page.news.empty()) {
    Text(Font::TEXT, letters_.Fit(Font::TEXT, page.news, 13, 364, false), kMiddle, 375, 13,
         ToneColor(page.news_tone, kAccent), Align::CENTER);
  }
}

void Pages::DrawFastboot(const Page& page) {
  Text(Font::TITLE, "fastbootd", kMiddle, 249, 38, kWhite, Align::CENTER, -1.2f);
  Text(Font::TEXT, "Userspace fastboot", kMiddle, 276, 16, kDim, Align::CENTER);
  const Color color = page.usb ? 0xa8eacb : 0xffd291;
  Box(85, 294, 242, 43, 21.5f, page.usb ? 0x10291f : 0x2b2114);
  Icon("usb", 111, 315, color, 22);
  Text(Font::STRONG, page.usb ? "USB host connected" : "Waiting for USB host", 210, 321, 16, color,
       Align::CENTER);
  canvas_->Fill(Path::Ellipse(303, 315, 4, 4), color);

  std::string line = page.device;
  for (const std::string& part : { page.slot.empty() ? "" : "Slot " + page.slot, page.version }) {
    if (!part.empty()) line += " \u00b7 " + part;
  }
  const std::string& last = page.news.empty() ? line : page.news;
  Text(Font::TEXT, letters_.Fit(Font::TEXT, last, 14, 364, false), kMiddle, 366, 14,
       ToneColor(page.news_tone, kAccent), Align::CENTER);
}

void Pages::DrawHeading(const Page& page, const Layout& layout) {
  if (page.expanded) return;
  const bool log = page.type != Page::MENU;
  for (size_t i = 0; i < layout.title.size(); i++) {
    Text(Font::TITLE,
         log ? letters_.Fit(Font::TITLE, layout.title[i], 30, 364, false) : layout.title[i],
         kMiddle, layout.title_y + i * (layout.title_size + 5), layout.title_size,
         ToneColor(page.tone, kWhite), Align::CENTER, log ? -.7f : -.6f);
  }
  float y = layout.text_y;
  for (const std::string& line : layout.text) {
    Text(log ? Font::STRONG : Font::TEXT, line, kMiddle, y, log ? 17 : 16,
         log ? ToneColor(page.tone, kAccent) : kDim, Align::CENTER);
    y += 24;
  }
  // In the space above the rows, which must not move.
  if (!log && !page.news.empty()) {
    Text(Font::TEXT, letters_.Fit(Font::TEXT, page.news, 15, 364, false), kMiddle,
         layout.text.empty() ? y - 10 : y, 15, ToneColor(page.news_tone, kAccent), Align::CENTER);
  }
}

void Pages::DrawProgress(const Page& page) {
  float y = 532;
  if (page.orbit.type == Orbit::PROGRESS) {
    Text(Font::TITLE, std::to_string(static_cast<int>(page.orbit.turn * 100)) + "%", kMiddle, 485,
         58, kCyan, Align::CENTER, -2);
  } else {
    y = 485;
  }
  if (!page.title.empty()) {
    Text(Font::STRONG, letters_.Fit(Font::STRONG, page.title, 23, 372, false), kMiddle, y, 23,
         ToneColor(page.tone, kWhite), Align::CENTER);
  }
  for (const std::string& text : page.text) {
    y += 31;
    Text(Font::TEXT, letters_.Fit(Font::TEXT, text, 15, 372, false), kMiddle, y, 15, kDim,
         Align::CENTER);
  }
}

void Pages::DrawLog(const Page& page, const Layout& layout) {
  const float top = layout.log_y;
  const float height = layout.log_height;
  const bool home = page.type == Page::HOME;
  const Path panel = Path::RoundRect(20.5f, top + .5f, 371, height - 1, 22);
  canvas_->Fill(panel, 0x0e1718);
  canvas_->Stroke(panel, 1, 0x26393b);
  const Color color = ToneColor(page.log_tone, kAccent);

  float y = top + 30;
  if (!home || page.expanded) {
    Icon("terminal", 48, top + 27, kAccent, 22);
    Text(Font::STRONG, page.log_title, 69, top + 33, 17, kWhite);
    Text(Font::STRONG, page.log_state, 333, top + 32, 14, color, Align::RIGHT);
    canvas_->Fill(Path::Ellipse(333 - letters_.Width(Font::STRONG, page.log_state, 14) - 16,
                                top + 27, 3.6f, 3.6f),
                  color);
    Icon(page.expanded ? "collapse" : "expand", 362, top + 27, kCyan, 20);
    Box(37, top + 53.5f, 338, 1, 0, 0x26393b);
    y = top + 81;
  }
  hits_.push_back({ 20, top, 372, home && !page.expanded ? height : 54, EXPAND });

  // Long lines go on below. The newest ones have to fit.
  constexpr float kTextWidth = 282;
  struct Line {
    const LogLine* from;
    std::string text;
    bool first;
  };
  std::vector<Line> lines;
  for (const LogLine& line : page.log) {
    bool first = true;
    for (std::string& text : letters_.Wrap(Font::MONO, line.text, 14, kTextWidth)) {
      lines.push_back({ &line, std::move(text), first });
      first = false;
    }
  }
  const float bottom = top + height - (page.command.empty() ? 14 : 120);
  const size_t space = std::max(1.f, floorf((bottom - y) / 24) + 1);
  for (size_t i = lines.size() > space ? lines.size() - space : 0; i < lines.size(); i++) {
    const bool last = lines[i].from == &page.log.back();
    if (lines[i].first) Text(Font::MONO, lines[i].from->time, 38, y, 13, 0x8ca5a8);
    Text(Font::MONO, lines[i].text, 94, y, 14,
         ToneColor(lines[i].from->tone, last ? color : Color(0xd5e3e4)));
    y += 24;
  }

  if (!page.command.empty()) {
    y += 29;
    Text(Font::TEXT, "Example command on your computer", 38, y, 14, kDim);
    Box(36, y + 17, 340, 46, 12, 0x1c3033);
    Text(Font::MONO, "$", 50, y + 46, 16, kAccent);
    Text(Font::MONO, page.command, 71, y + 46, 15, kCyan);
  }
}

void Pages::DrawFile(const Page& page) {
  const Path panel = Path::RoundRect(12.5f, 66.5f, 387, 639, 22);
  canvas_->Fill(panel, 0x0e1718);
  canvas_->Stroke(panel, 1, 0x26393b);
  Icon("log", 40, 90, kAccent, 22);
  Text(Font::STRONG, letters_.Fit(Font::STRONG, page.title, 17, 250, true), 61, 96, 17, kWhite);
  Text(Font::STRONG, page.log_state, 380, 95, 14, kAccent, Align::RIGHT);
  Box(29, 113.5f, 354, 1, 0, 0x26393b);
  float y = 129;
  for (const LogLine& line : page.log) {
    Text(Font::MONO, line.text, 29, y, 10, 0xd5e3e4);
    y += 13.6f;
  }
}

void Pages::DrawRows(const Page& page, const Layout& layout) {
  const size_t end = std::min(page.rows.size(), page.first + layout.visible);
  const float height = layout.row_height;
  const float middle = height / 2;
  constexpr float kLabelWidth = 256;
  for (size_t i = page.first; i < end; i++) {
    const Row& row = page.rows[i];
    const bool on = i == page.selected;
    const float y = layout.rows_y + (i - page.first) * layout.row_distance;
    const Color plate = on ? (row.danger ? kRed : kCyan) : row.danger ? Color(0x351e1e) : kPlate;
    const Color color = on                          ? (row.danger ? Color(0x540b09) : kInk)
                        : row.danger || row.warning ? kRed
                                                    : kWhite;
    const Color detail = on || row.danger || row.warning ? color : kAccent;
    Box(20, y, 372, height, std::min(22.f, height / 3), plate);
    Icon(row.icon, 55, y + middle, detail, 25);
    const Font font = on ? Font::STRONG : Font::TEXT;
    float size = 18;
    while (size > 15 && letters_.Width(font, row.label, size) > kLabelWidth) size -= .5f;
    // The end of a file name matters, as it has the type.
    const bool file = row.label.ends_with(".zip");
    Text(font, letters_.Fit(font, row.label, size, kLabelWidth, file), 85, y + middle + 6.5f, size,
         color);
    Icon(on ? "enter" : "right", 360, y + middle, on ? color : Color(0x83999d), 20);
    hits_.push_back({ 20, y, 372, height, static_cast<int>(i) });
  }
  if (layout.visible < page.rows.size()) {
    const float way = layout.visible * layout.row_distance - 6;
    const float size = way * layout.visible / page.rows.size();
    const float start = way * page.first / page.rows.size();
    Box(400, layout.rows_y, 3, way, 1.5f, kPlate);
    Box(400, layout.rows_y + start, 3, size, 1.5f, kAccent);
  }
}

void Pages::DrawKeys(const Page& page) {
  const bool file = page.type == Page::FILE;
  Box(24, 717.5f, 364, 1, 0, 0x253234);
  Text(
      Font::TEXT,
      file ? "Volume to turn pages \u00b7 Power to close" : "Volume to move \u00b7 Power to select",
      kMiddle, 749, 14, kDim, Align::CENTER);
  struct Key {
    const char* icon;
    float x, width;
    int target;
  };
  for (const Key& key : { Key{ "back", 20, 77, BACK },
                          { "up", 104, 69, UP },
                          { "down", 180, 69, DOWN },
                          { "reboot", 256, 136, POWER } }) {
    const bool power = key.target == POWER;
    const bool works = key.target != BACK || page.back;
    Box(key.x, 770, key.width, 54, 24, power ? Color(0x233e41) : kPlate);
    Icon(key.icon, key.x + (power ? 33 : key.width / 2), 797, works ? kCyan : Color(0x4b5c5f), 22);
    if (power) Text(Font::STRONG, "Power", key.x + 55, 802, 16, kCyan);
    if (works) hits_.push_back({ key.x - 3, 762, key.width + 6, 70, key.target });
  }
}

}  // namespace lineage_enhanced
