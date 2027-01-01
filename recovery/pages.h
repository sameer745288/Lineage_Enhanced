/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <string>
#include <string_view>
#include <vector>

#include "canvas.h"
#include "planet.h"

namespace lineage_enhanced {

struct Row {
  std::string label;
  const char* icon;  // See pages.cpp for the names.
  bool danger = false;
  bool warning = false;
};

enum class Tone { NORMAL, GOOD, WARNING, BAD };

struct LogLine {
  std::string time;
  std::string text;
  Tone tone = Tone::NORMAL;
};

// What is on the display. Recovery fills it in, Pages draws it.
struct Page {
  enum Type {
    HOME,      // The main menu.
    FASTBOOT,  // The menu of fastbootd.
    MENU,      // Any other menu.
    LOG,       // Something runs and tells about it, such as a sideload.
    FILE,      // Shows a file.
    PROGRESS,  // Something runs without any text.
  } type = HOME;

  bool fastboot = false;
  int battery = -1;  // Negative if there is none.
  bool charging = false;

  std::string device;
  std::string slot;
  std::string version;
  std::string release;
  bool usb = false;

  std::string title;
  Tone tone = Tone::NORMAL;
  std::vector<std::string> text;
  // The last thing that happened.
  std::string news;
  Tone news_tone = Tone::NORMAL;

  std::vector<Row> rows;
  size_t selected = 0;
  size_t first = 0;   // The first visible row.
  bool back = false;  // If there is something to go back to.

  std::string log_title;
  std::string log_state;
  Tone log_tone = Tone::NORMAL;
  std::vector<LogLine> log;
  std::string command;  // An example for the computer.
  bool expanded = false;

  Orbit orbit;
};

class Pages {
 public:
  // What a touch can hit. Rows count from 0.
  enum Target : int { NOTHING = -1, BACK = -2, UP = -3, DOWN = -4, POWER = -5, EXPAND = -6 };

  // The size of the letters in a file, and of the space for them.
  static constexpr int kFileColumns = 58;
  static constexpr int kFileRows = 42;

  bool Load(std::string_view letters, std::string_view planet, std::string_view name);

  // How large a unit of the design is on this canvas.
  void SetSize(int width, int height);
  float scale() const {
    return matrix_.a;
  }

  // The number of rows that fit. Ask before Draw() and choose page.first with it.
  size_t VisibleRows(const Page& page) const;

  void Draw(Canvas& canvas, const Page& page);

  // What is at this pixel on the last page.
  int Find(int x, int y) const;

  // The distance of two rows in pixels.
  int RowDistance() const;

 private:
  struct Layout {
    float planet_y = 0;
    float planet_scale = 0;
    float title_y = 0;
    float title_size = 0;
    std::vector<std::string> title;
    float text_y = 0;
    std::vector<std::string> text;
    float rows_y = 0;
    float row_height = 67;
    float row_distance = 73;
    float log_y = 0;
    float log_height = 0;
    size_t visible = 0;
  };

  struct Hit {
    float x, y, width, height;
    int target;
  };

  Layout Arrange(const Page& page) const;
  // Title and text from this height on. Returns the height of the last line.
  float ArrangeHeading(const Page& page, float y, Layout* layout) const;

  void Text(Font font, std::string_view text, float x, float y, float size, Color color,
            Align align = Align::LEFT, float spacing = 0);
  void Box(float x, float y, float width, float height, float radius, Color color);
  void Icon(std::string_view name, float x, float y, Color color, float size = 24);

  void DrawHeader(const Page& page);
  void DrawHome(const Page& page, const Layout& layout);
  void DrawFastboot(const Page& page);
  void DrawHeading(const Page& page, const Layout& layout);
  void DrawProgress(const Page& page);
  void DrawLog(const Page& page, const Layout& layout);
  void DrawFile(const Page& page);
  void DrawRows(const Page& page, const Layout& layout);
  void DrawKeys(const Page& page);

  Letters letters_;
  Planet planet_;
  Path name_;
  Path enhanced_;
  Matrix matrix_;
  std::vector<Hit> hits_;
  Canvas* canvas_ = nullptr;
};

}  // namespace lineage_enhanced
