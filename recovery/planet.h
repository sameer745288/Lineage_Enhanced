/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <deque>
#include <string_view>
#include <vector>

#include "canvas.h"

namespace lineage_enhanced {

// What the moon does on its way around Jupiter.
struct Orbit {
  enum { NONE, PROGRESS, LOOP } type = NONE;
  // 0 to 1, where 1 is one time around.
  float turn = 0;
};

// Jupiter with its ring, and a moon which shows progress. In teal, as recovery has no wallpaper.
class Planet {
 public:
  // See artwork/generate.py for the format.
  bool Load(std::string_view data);

  // The center of the planet is at x, y.
  void Draw(Canvas& canvas, float x, float y, float scale, const Orbit& orbit);

 private:
  struct Shape {
    Path path;
    float width;
    bool round;
    Color color;
  };

  // The picture in one size. Drawing it takes long, so the last ones are kept.
  struct Picture {
    float scale;
    bool blue_first;
    bool layers;
    std::vector<Canvas> parts;
  };

  const Picture& Get(float scale, bool blue_first, bool layers);

  std::vector<Shape> rear_;
  std::vector<Shape> surface_;
  std::vector<Shape> front_;
  std::deque<Picture> pictures_;
};

}  // namespace lineage_enhanced
