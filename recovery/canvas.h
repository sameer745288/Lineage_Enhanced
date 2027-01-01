/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <stdint.h>

#include <functional>
#include <map>
#include <string>
#include <string_view>
#include <tuple>
#include <unordered_map>
#include <utility>
#include <vector>

// A small drawing library for recovery, which has none: smooth shapes, lines and letters.
namespace lineage_enhanced {

struct Color {
  uint8_t r = 0;
  uint8_t g = 0;
  uint8_t b = 0;
  float alpha = 1;

  constexpr Color() = default;
  constexpr Color(uint32_t rgb, float alpha = 1)
      : r(rgb >> 16 & 0xff), g(rgb >> 8 & 0xff), b(rgb & 0xff), alpha(alpha) {}
};

struct Vec {
  float x = 0;
  float y = 0;
};

// x' = a * x + c * y + e, y' = b * x + d * y + f
struct Matrix {
  float a = 1, b = 0, c = 0, d = 1, e = 0, f = 0;

  static Matrix Translate(float x, float y) {
    return { 1, 0, 0, 1, x, y };
  }
  static Matrix Scale(float scale) {
    return { scale, 0, 0, scale, 0, 0 };
  }
  static Matrix Rotate(float degrees);

  // Applies the other one first.
  Matrix operator*(const Matrix& o) const;
  Vec operator*(const Vec& p) const {
    return { a * p.x + c * p.y + e, b * p.x + d * p.y + f };
  }
  float scale() const;
};

using Polyline = std::vector<Vec>;

class Path {
 public:
  Path() = default;
  // Reads the "d" of an SVG path. What follows a mistake is left out.
  explicit Path(std::string_view svg);

  static Path RoundRect(float x, float y, float width, float height, float radius);
  static Path Ellipse(float x, float y, float rx, float ry);

  void MoveTo(Vec p);
  void LineTo(Vec p);
  void CurveTo(Vec c1, Vec c2, Vec p);
  void QuadTo(Vec c, Vec p);
  // As in SVG.
  void ArcTo(float rx, float ry, float rotation, bool large, bool sweep, Vec p);
  void Close();
  void Transform(const Matrix& matrix);

  bool empty() const {
    return steps_.empty();
  }

  // The path as straight lines. The flag tells if a line goes back to its start.
  std::vector<std::pair<Polyline, bool>> Flatten(const Matrix& matrix) const;

 private:
  struct Step {
    enum { MOVE, LINE, CURVE, CLOSE } type;
    Vec c1, c2, p;
  };

  std::vector<Step> steps_;
  Vec start_;
  Vec last_;
};

// How much of each pixel a shape covers, 0 to 255.
struct Mask {
  int x = 0;
  int y = 0;
  int width = 0;
  int height = 0;
  std::vector<uint8_t> data;
};

enum class Font { TEXT, STRONG, TITLE, MONO };
enum class Align { LEFT, CENTER, RIGHT };

// The letters of all fonts, as outlines.
class Letters {
 public:
  // See artwork/generate.py for the format.
  bool Load(std::string_view data);

  float Width(Font font, std::string_view text, float size, float spacing = 0) const;

  // Shortens the text with an ellipsis. In the middle for a path, whose end matters most.
  std::string Fit(Font font, std::string_view text, float size, float width, bool path) const;
  std::vector<std::string> Wrap(Font font, std::string_view text, float size, float width) const;
  // As above, but with lines of about the same length.
  std::vector<std::string> Balance(Font font, std::string_view text, float size, float width) const;

 private:
  friend class Canvas;

  struct Letter {
    float width = 0;
    Path path;
  };

  const Letter* Find(Font font, uint32_t code) const;
  const Mask& Draw(Font font, uint32_t code, float size, int quarter);

  std::unordered_map<uint32_t, Letter> letters_[4];
  std::map<std::tuple<int, uint32_t, int, int>, Mask> drawn_;
};

// Pixels with red, green, blue and alpha. The colors are already multiplied with alpha.
class Canvas {
 public:
  using Shader = std::function<Color(float x, float y)>;

  Canvas(int width, int height);
  // Draws into pixels of someone else.
  Canvas(uint8_t* pixels, int width, int height, int row_bytes);
  Canvas(const Canvas&) = delete;
  Canvas(Canvas&&) = default;
  Canvas& operator=(const Canvas&) = delete;
  Canvas& operator=(Canvas&&) = default;

  // For displays which want blue first.
  void set_blue_first(bool blue_first) {
    blue_first_ = blue_first;
  }
  bool blue_first() const {
    return blue_first_;
  }

  int width() const {
    return width_;
  }
  int height() const {
    return height_;
  }
  uint8_t* pixel(int x, int y) {
    return pixels_ + y * row_bytes_ + x * 4;
  }
  const uint8_t* pixel(int x, int y) const {
    return pixels_ + y * row_bytes_ + x * 4;
  }

  Matrix matrix;

  void Clear(Color color);

  void Fill(const Path& path, Color color);
  void Fill(const Path& path, const Shader& shader);
  void Stroke(const Path& path, float width, Color color, bool round = true);
  void Text(Letters& letters, Font font, std::string_view text, float x, float y, float size,
            Color color, Align align = Align::LEFT, float spacing = 0);

  // Draws the other one with its top left corner at this pixel.
  void Draw(const Canvas& other, int x, int y, float alpha = 1);
  // Removes everything outside of the path.
  void Clip(const Path& path);

 private:
  void Blend(const Mask& mask, Color color);
  void BlendRow(int x, int y, const uint8_t* coverage, int count, Color color);

  std::vector<uint8_t> own_;
  uint8_t* pixels_;
  int width_;
  int height_;
  int row_bytes_;
  bool blue_first_ = false;
};

}  // namespace lineage_enhanced
