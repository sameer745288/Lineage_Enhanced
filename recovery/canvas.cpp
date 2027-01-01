/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#include "canvas.h"

#include <ctype.h>
#include <math.h>
#include <stdlib.h>
#include <string.h>

#include <algorithm>
#include <tuple>

namespace lineage_enhanced {

namespace {

constexpr float kPi = 3.14159265f;
// Each row of pixels is looked at in this many lines.
constexpr int kLines = 16;

// Turns outlines into how much of each pixel they cover. What is inside more than once counts once.
class Rasterizer {
 public:
  Rasterizer(int left, int top, int right, int bottom)
      : left_(left), top_(top), right_(right), bottom_(bottom) {}

  void Add(const Polyline& line) {
    for (size_t i = 0; i < line.size(); i++) {
      Add(line[i], line[(i + 1) % line.size()]);
    }
  }

  void Add(Vec a, Vec b) {
    if (!isfinite(a.x) || !isfinite(a.y) || !isfinite(b.x) || !isfinite(b.y)) return;
    int direction = 1;
    if (a.y > b.y) {
      std::swap(a, b);
      direction = -1;
    }
    if (a.y == b.y || b.y <= top_ || a.y >= bottom_) return;
    edges_.push_back({ a.y, b.y, a.x, (b.x - a.x) / (b.y - a.y), direction });
    min_x_ = std::min({ min_x_, a.x, b.x });
    max_x_ = std::max({ max_x_, a.x, b.x });
    max_y_ = std::max(max_y_, b.y);
  }

  // Calls row(y, x, coverage, count) for each row with something in it.
  template <typename Row>
  void Run(Row row) {
    if (edges_.empty() || left_ >= right_) return;
    std::sort(edges_.begin(), edges_.end(),
              [](const Edge& a, const Edge& b) { return a.top < b.top; });

    const int count = right_ - left_;
    std::vector<float> part(count + 2), whole(count + 2);
    std::vector<uint8_t> coverage(count);
    std::vector<std::pair<float, int>> crossings;
    std::vector<size_t> active;
    size_t next = 0;

    const int first = std::max<int>(top_, floorf(edges_[0].top));
    const int last = std::min<float>(bottom_, ceilf(max_y_));
    for (int y = first; y < last; y++) {
      int from = count;
      int to = 0;
      for (int i = 0; i < kLines; i++) {
        const float line = y + (i + .5f) / kLines;
        while (next < edges_.size() && edges_[next].top <= line) active.push_back(next++);
        crossings.clear();
        for (size_t k = 0; k < active.size();) {
          const Edge& edge = edges_[active[k]];
          if (edge.bottom <= line) {
            active[k] = active.back();
            active.pop_back();
            continue;
          }
          crossings.emplace_back(edge.x + (line - edge.top) * edge.slope, edge.direction);
          k++;
        }
        std::sort(crossings.begin(), crossings.end());

        int inside = 0;
        float start = 0;
        for (const auto& [x, direction] : crossings) {
          const int before = inside;
          inside += direction;
          if (before == 0) {
            start = x;
          } else if (inside == 0) {
            const float a = std::clamp<float>(start - left_, 0, count);
            const float b = std::clamp<float>(x - left_, 0, count);
            if (b <= a) continue;
            const int ia = a;
            const int ib = b;
            if (ia == ib) {
              part[ia] += b - a;
            } else {
              part[ia] += ia + 1 - a;
              part[ib] += b - ib;
              whole[ia + 1] += 1;
              whole[ib] -= 1;
            }
            from = std::min(from, ia);
            to = std::max(to, std::min(ib + 1, count));
          }
        }
      }
      if (from >= to) continue;
      float sum = 0;
      for (int x = from; x < to; x++) {
        sum += whole[x];
        coverage[x] = std::min<int>(255, (sum + part[x]) * 255 / kLines + .5f);
      }
      std::fill(part.begin() + from, part.begin() + to + 1, 0);
      std::fill(whole.begin() + from, whole.begin() + to + 1, 0);
      row(y, left_ + from, &coverage[from], to - from);
    }
  }

  Mask ToMask() {
    Mask mask;
    if (edges_.empty()) return mask;
    left_ = std::max<float>(left_, floorf(min_x_));
    right_ = std::min<float>(right_, ceilf(max_x_) + 1);
    const int top = std::max<float>(
        top_,
        floorf(std::min_element(edges_.begin(), edges_.end(), [](const Edge& a, const Edge& b) {
                 return a.top < b.top;
               })->top));
    const int bottom = std::min<float>(bottom_, ceilf(max_y_));
    if (left_ >= right_ || top >= bottom) return mask;
    mask = { left_, top, right_ - left_, bottom - top, {} };
    mask.data.resize(static_cast<size_t>(mask.width) * mask.height);
    Run([&mask](int y, int x, const uint8_t* coverage, int count) {
      memcpy(&mask.data[static_cast<size_t>(y - mask.y) * mask.width + x - mask.x], coverage,
             count);
    });
    return mask;
  }

 private:
  struct Edge {
    float top, bottom, x, slope;
    int direction;
  };

  int left_, top_, right_, bottom_;
  float min_x_ = 1e9f, max_x_ = -1e9f, max_y_ = -1e9f;
  std::vector<Edge> edges_;
};

// A line as outlines: one box for each piece, and a dot where pieces meet.
void AddLine(Rasterizer& raster, const Polyline& points, bool closed, float width, bool round) {
  const float radius = width / 2;
  const int corners = std::clamp<int>(ceilf(kPi / acosf(std::max(0.f, 1 - .08f / radius))), 6, 48);
  const auto dot = [&](Vec center) {
    Polyline outline(corners);
    for (int i = 0; i < corners; i++) {
      const float angle = -2 * kPi * i / corners;
      outline[i] = { center.x + radius * cosf(angle), center.y + radius * sinf(angle) };
    }
    raster.Add(outline);
  };

  const size_t count = points.size();
  if (count == 1 && round) dot(points[0]);
  if (count < 2) return;
  for (size_t i = 0; i + (closed ? 0 : 1) < count; i++) {
    const Vec a = points[i];
    const Vec b = points[(i + 1) % count];
    const float length = hypotf(b.x - a.x, b.y - a.y);
    if (length > 0) {
      const Vec side = { (a.y - b.y) / length * radius, (b.x - a.x) / length * radius };
      raster.Add({ { a.x + side.x, a.y + side.y },
                   { b.x + side.x, b.y + side.y },
                   { b.x - side.x, b.y - side.y },
                   { a.x - side.x, a.y - side.y } });
    }
    if (i > 0 || closed || round) dot(a);
  }
  if (!closed && round) dot(points[count - 1]);
}

uint32_t NextCode(std::string_view text, size_t* at) {
  const uint8_t first = text[(*at)++];
  if (first < 0x80) return first;
  const int more = first >= 0xf0 ? 3 : first >= 0xe0 ? 2 : first >= 0xc0 ? 1 : 0;
  if (more == 0) return '?';
  uint32_t code = first & (0x3f >> more);
  for (int i = 0; i < more; i++) {
    if (*at >= text.size() || (text[*at] & 0xc0) != 0x80) return '?';
    code = code << 6 | (text[(*at)++] & 0x3f);
  }
  return code;
}

bool IsStart(char c) {
  return (c & 0xc0) != 0x80;
}

constexpr std::string_view kEllipsis = "\u2026";

}  // namespace

Matrix Matrix::Rotate(float degrees) {
  const float angle = degrees * kPi / 180;
  return { cosf(angle), sinf(angle), -sinf(angle), cosf(angle), 0, 0 };
}

Matrix Matrix::operator*(const Matrix& o) const {
  return { a * o.a + c * o.b, b * o.a + d * o.b,     a * o.c + c * o.d,
           b * o.c + d * o.d, a * o.e + c * o.f + e, b * o.e + d * o.f + f };
}

float Matrix::scale() const {
  return sqrtf(fabsf(a * d - b * c));
}

Path::Path(std::string_view svg) {
  const std::string text(svg);
  const char* at = text.c_str();
  const auto skip = [&at] {
    while (*at == ' ' || *at == ',' || *at == '\n' || *at == '\t') at++;
  };
  bool good = true;
  const auto number = [&]() -> float {
    skip();
    char* end;
    const float value = strtof(at, &end);
    if (end == at) good = false;
    at = end;
    return value;
  };
  // The two flags of an arc may have no space behind them.
  const auto flag = [&]() -> bool {
    skip();
    if (*at != '0' && *at != '1') {
      good = false;
      return false;
    }
    return *at++ == '1';
  };

  char command = 0;
  char before = 0;
  Vec control;
  while (true) {
    skip();
    if (*at == 0) break;
    if (isalpha(*at)) {
      command = *at++;
    } else if (command == 0 || command == 'Z' || command == 'z') {
      break;
    }
    const bool relative = islower(command);
    const Vec base = relative ? last_ : Vec{};
    const auto point = [&]() -> Vec {
      const float x = number();
      const float y = number();
      return { base.x + x, base.y + y };
    };
    const char kind = toupper(command);
    switch (kind) {
      case 'M': {
        const Vec p = point();
        if (good) MoveTo(p);
        command = relative ? 'l' : 'L';
        break;
      }
      case 'L': {
        const Vec p = point();
        if (good) LineTo(p);
        break;
      }
      case 'H': {
        const float x = base.x + number();
        if (good) LineTo({ x, last_.y });
        break;
      }
      case 'V': {
        const float y = base.y + number();
        if (good) LineTo({ last_.x, y });
        break;
      }
      case 'C':
      case 'S': {
        const Vec mirrored = { 2 * last_.x - control.x, 2 * last_.y - control.y };
        const Vec c1 = kind == 'C' ? point() : before == 'C' || before == 'S' ? mirrored : last_;
        const Vec c2 = point();
        const Vec p = point();
        if (good) CurveTo(c1, c2, p);
        control = c2;
        break;
      }
      case 'Q':
      case 'T': {
        const Vec mirrored = { 2 * last_.x - control.x, 2 * last_.y - control.y };
        const Vec c = kind == 'Q' ? point() : before == 'Q' || before == 'T' ? mirrored : last_;
        const Vec p = point();
        if (good) QuadTo(c, p);
        control = c;
        break;
      }
      case 'A': {
        const float rx = number();
        const float ry = number();
        const float rotation = number();
        const bool large = flag();
        const bool sweep = flag();
        const Vec p = point();
        if (good) ArcTo(rx, ry, rotation, large, sweep, p);
        break;
      }
      case 'Z':
        Close();
        break;
      default:
        good = false;
    }
    if (!good) break;
    before = kind;
  }
}

Path Path::RoundRect(float x, float y, float width, float height, float radius) {
  const float r = std::min({ radius, width / 2, height / 2 });
  Path path;
  path.MoveTo({ x + r, y });
  path.LineTo({ x + width - r, y });
  path.ArcTo(r, r, 0, false, true, { x + width, y + r });
  path.LineTo({ x + width, y + height - r });
  path.ArcTo(r, r, 0, false, true, { x + width - r, y + height });
  path.LineTo({ x + r, y + height });
  path.ArcTo(r, r, 0, false, true, { x, y + height - r });
  path.LineTo({ x, y + r });
  path.ArcTo(r, r, 0, false, true, { x + r, y });
  path.Close();
  return path;
}

Path Path::Ellipse(float x, float y, float rx, float ry) {
  Path path;
  path.MoveTo({ x - rx, y });
  path.ArcTo(rx, ry, 0, false, true, { x + rx, y });
  path.ArcTo(rx, ry, 0, false, true, { x - rx, y });
  path.Close();
  return path;
}

void Path::MoveTo(Vec p) {
  steps_.push_back({ Step::MOVE, {}, {}, p });
  start_ = last_ = p;
}

void Path::LineTo(Vec p) {
  steps_.push_back({ Step::LINE, {}, {}, p });
  last_ = p;
}

void Path::CurveTo(Vec c1, Vec c2, Vec p) {
  steps_.push_back({ Step::CURVE, c1, c2, p });
  last_ = p;
}

void Path::QuadTo(Vec c, Vec p) {
  const Vec a = last_;
  CurveTo({ a.x + (c.x - a.x) * 2 / 3, a.y + (c.y - a.y) * 2 / 3 },
          { p.x + (c.x - p.x) * 2 / 3, p.y + (c.y - p.y) * 2 / 3 }, p);
}

void Path::ArcTo(float rx, float ry, float rotation, bool large, bool sweep, Vec p) {
  const Vec from = last_;
  rx = fabsf(rx);
  ry = fabsf(ry);
  if (from.x == p.x && from.y == p.y) return;
  if (rx == 0 || ry == 0) {
    LineTo(p);
    return;
  }
  // See "Conversion from endpoint to center parameterization" in the SVG specification.
  const float cosine = cosf(rotation * kPi / 180);
  const float sine = sinf(rotation * kPi / 180);
  const float hx = (from.x - p.x) / 2;
  const float hy = (from.y - p.y) / 2;
  const float x1 = cosine * hx + sine * hy;
  const float y1 = -sine * hx + cosine * hy;
  const float reach = x1 * x1 / (rx * rx) + y1 * y1 / (ry * ry);
  if (reach > 1) {
    rx *= sqrtf(reach);
    ry *= sqrtf(reach);
  }
  const float under = rx * rx * y1 * y1 + ry * ry * x1 * x1;
  float factor = sqrtf(std::max(0.f, (rx * rx * ry * ry - under) / under));
  if (large == sweep) factor = -factor;
  const float cx1 = factor * rx * y1 / ry;
  const float cy1 = -factor * ry * x1 / rx;
  const float cx = cosine * cx1 - sine * cy1 + (from.x + p.x) / 2;
  const float cy = sine * cx1 + cosine * cy1 + (from.y + p.y) / 2;
  const float start = atan2f((y1 - cy1) / ry, (x1 - cx1) / rx);
  float turn = atan2f((-y1 - cy1) / ry, (-x1 - cx1) / rx) - start;
  if (sweep && turn < 0) turn += 2 * kPi;
  if (!sweep && turn > 0) turn -= 2 * kPi;

  const int parts = std::max<int>(1, ceilf(fabsf(turn) / (kPi / 2) - .001f));
  const float step = turn / parts;
  const float pull = 4.f / 3 * tanf(step / 4);
  const auto place = [&](float x, float y) -> Vec {
    return { cx + cosine * rx * x - sine * ry * y, cy + sine * rx * x + cosine * ry * y };
  };
  for (int i = 0; i < parts; i++) {
    const float a = start + step * i;
    const float b = a + step;
    CurveTo(place(cosf(a) - pull * sinf(a), sinf(a) + pull * cosf(a)),
            place(cosf(b) + pull * sinf(b), sinf(b) - pull * cosf(b)),
            i == parts - 1 ? p : place(cosf(b), sinf(b)));
  }
}

void Path::Close() {
  steps_.push_back({ Step::CLOSE, {}, {}, start_ });
  last_ = start_;
}

void Path::Transform(const Matrix& matrix) {
  for (Step& step : steps_)
    step = { step.type, matrix * step.c1, matrix * step.c2, matrix * step.p };
  start_ = matrix * start_;
  last_ = matrix * last_;
}

std::vector<std::pair<Polyline, bool>> Path::Flatten(const Matrix& matrix) const {
  std::vector<std::pair<Polyline, bool>> lines;
  Polyline line;
  const auto finish = [&](bool closed) {
    if (closed && line.size() > 1 && line.front().x == line.back().x &&
        line.front().y == line.back().y) {
      line.pop_back();
    }
    if (!line.empty()) lines.emplace_back(std::move(line), closed);
    line.clear();
  };
  Vec start;
  for (const Step& step : steps_) {
    const Vec p = matrix * step.p;
    if (step.type == Step::MOVE) {
      finish(false);
      start = p;
      line.push_back(p);
      continue;
    }
    if (step.type == Step::CLOSE) {
      finish(true);
      continue;
    }
    if (line.empty()) line.push_back(start);
    if (step.type == Step::LINE) {
      line.push_back(p);
      continue;
    }
    const Vec a = line.back();
    const Vec b = matrix * step.c1;
    const Vec c = matrix * step.c2;
    // The further the curve is from a straight line, the more pieces.
    const float bend = std::max(hypotf(a.x - 2 * b.x + c.x, a.y - 2 * b.y + c.y),
                                hypotf(b.x - 2 * c.x + p.x, b.y - 2 * c.y + p.y));
    const int pieces = std::clamp<float>(ceilf(sqrtf(bend * .75f / .08f)), 1, 100);
    for (int i = 1; i < pieces; i++) {
      const float t = static_cast<float>(i) / pieces;
      const float u = 1 - t;
      const float wa = u * u * u, wb = 3 * u * u * t, wc = 3 * u * t * t, wp = t * t * t;
      line.push_back(
          { wa * a.x + wb * b.x + wc * c.x + wp * p.x, wa * a.y + wb * b.y + wc * c.y + wp * p.y });
    }
    line.push_back(p);
  }
  finish(false);
  return lines;
}

bool Letters::Load(std::string_view data) {
  static constexpr std::pair<std::string_view, Font> kNames[] = {
    { "text", Font::TEXT },
    { "strong", Font::STRONG },
    { "title", Font::TITLE },
    { "mono", Font::MONO },
  };
  std::unordered_map<uint32_t, Letter>* font = nullptr;
  while (!data.empty()) {
    const size_t end = data.find('\n');
    const std::string line(data.substr(0, end));
    data.remove_prefix(end == std::string_view::npos ? data.size() : end + 1);
    if (line.empty()) continue;
    if (line.starts_with("font ")) {
      font = nullptr;
      for (const auto& [name, id] : kNames) {
        if (line.substr(5) == name) font = &letters_[static_cast<int>(id)];
      }
      continue;
    }
    if (font == nullptr) return false;
    char* at;
    const uint32_t code = strtoul(line.c_str(), &at, 10);
    const float width = strtof(at, &at);
    font->insert_or_assign(code, Letter{ width / 1000, Path(at) });
  }
  return std::all_of(std::begin(letters_), std::end(letters_),
                     [](const auto& letters) { return letters.contains('?'); });
}

const Letters::Letter* Letters::Find(Font font, uint32_t code) const {
  const auto& letters = letters_[static_cast<int>(font)];
  auto letter = letters.find(code);
  if (letter == letters.end()) letter = letters.find(code < ' ' ? ' ' : '?');
  return letter == letters.end() ? nullptr : &letter->second;
}

const Mask& Letters::Draw(Font font, uint32_t code, float size, int quarter) {
  const auto key =
      std::make_tuple(static_cast<int>(font), code, static_cast<int>(size * 16), quarter);
  const auto known = drawn_.find(key);
  if (known != drawn_.end()) return known->second;
  // Only a few sizes are in use, so this is never reached. It keeps the memory in bounds.
  if (drawn_.size() > 4000) drawn_.clear();

  Mask mask;
  if (const Letter* letter = Find(font, code)) {
    const int reach = std::min(size * 2 + 2, 2000.f);
    Rasterizer raster(-reach, -reach, reach, reach);
    const Matrix matrix = { size / 1000, 0, 0, size / 1000, quarter / 4.f, 0 };
    for (const auto& [line, closed] : letter->path.Flatten(matrix)) raster.Add(line);
    mask = raster.ToMask();
  }
  return drawn_.emplace(key, std::move(mask)).first->second;
}

float Letters::Width(Font font, std::string_view text, float size, float spacing) const {
  float width = 0;
  int count = 0;
  for (size_t at = 0; at < text.size(); count++) {
    if (const Letter* letter = Find(font, NextCode(text, &at))) width += letter->width * size;
  }
  return width + spacing * count;
}

std::string Letters::Fit(Font font, std::string_view text, float size, float width,
                         bool path) const {
  if (Width(font, text, size) <= width) return std::string(text);
  size_t keep = text.size();
  while (keep > 0) {
    keep--;
    std::string shorter;
    if (path) {
      size_t head = keep / 3;
      size_t tail = text.size() - (keep - head);
      while (head > 0 && !IsStart(text[head])) head--;
      while (tail < text.size() && !IsStart(text[tail])) tail++;
      shorter.append(text.substr(0, head)).append(kEllipsis).append(text.substr(tail));
    } else {
      if (!IsStart(text[keep])) continue;
      size_t end = keep;
      while (end > 0 && text[end - 1] == ' ') end--;
      shorter.append(text.substr(0, end)).append(kEllipsis);
    }
    if (Width(font, shorter, size) <= width) return shorter;
  }
  return std::string(kEllipsis);
}

std::vector<std::string> Letters::Wrap(Font font, std::string_view text, float size,
                                       float width) const {
  std::vector<std::string> lines;
  while (!text.empty() && text.front() == ' ') text.remove_prefix(1);
  while (!text.empty()) {
    size_t end = 0;
    size_t space = 0;
    while (end < text.size()) {
      size_t next = end;
      NextCode(text, &next);
      if (end > 0 && Width(font, text.substr(0, next), size) > width) break;
      if (text[end] == ' ') space = end;
      end = next;
    }
    // Between words if possible.
    if (end < text.size() && text[end] != ' ' && space > 0) end = space;
    lines.emplace_back(text.substr(0, end));
    text.remove_prefix(end);
    while (!text.empty() && text.front() == ' ') text.remove_prefix(1);
  }
  return lines;
}

std::vector<std::string> Letters::Balance(Font font, std::string_view text, float size,
                                          float width) const {
  std::vector<std::string> lines = Wrap(font, text, size, width);
  if (lines.size() < 2) return lines;
  float narrow = width / 2;
  while (width - narrow > 2) {
    const float middle = (width + narrow) / 2;
    std::vector<std::string> shorter = Wrap(font, text, size, middle);
    if (shorter.size() > lines.size()) {
      narrow = middle;
    } else {
      width = middle;
      lines = std::move(shorter);
    }
  }
  return lines;
}

Canvas::Canvas(int width, int height)
    : own_(static_cast<size_t>(width) * height * 4),
      pixels_(own_.data()),
      width_(width),
      height_(height),
      row_bytes_(width * 4) {}

Canvas::Canvas(uint8_t* pixels, int width, int height, int row_bytes)
    : pixels_(pixels), width_(width), height_(height), row_bytes_(row_bytes) {}

void Canvas::Clear(Color color) {
  if (blue_first_) std::swap(color.r, color.b);
  const uint8_t alpha = lroundf(color.alpha * 255);
  const uint8_t value[] = { static_cast<uint8_t>(color.r * alpha / 255),
                            static_cast<uint8_t>(color.g * alpha / 255),
                            static_cast<uint8_t>(color.b * alpha / 255), alpha };
  uint32_t word;
  memcpy(&word, value, sizeof(word));
  for (int y = 0; y < height_; y++) {
    uint32_t* row = reinterpret_cast<uint32_t*>(pixel(0, y));
    std::fill(row, row + width_, word);
  }
}

void Canvas::BlendRow(int x, int y, const uint8_t* coverage, int count, Color color) {
  if (blue_first_) std::swap(color.r, color.b);
  const int strength = lroundf(color.alpha * 65536 / 255);
  const int source[] = { color.r, color.g, color.b, 255 };
  uint8_t* to = pixel(x, y);
  for (int i = 0; i < count; i++, to += 4) {
    const int alpha = coverage[i] * strength;
    if (alpha >= 65280) {
      for (int k = 0; k < 4; k++) to[k] = source[k];
    } else if (alpha > 0) {
      for (int k = 0; k < 4; k++) to[k] += ((source[k] - to[k]) * alpha + 32768) >> 16;
    }
  }
}

void Canvas::Blend(const Mask& mask, Color color) {
  const int from = std::max(0, -mask.x);
  const int to = std::min(mask.width, width_ - mask.x);
  if (from >= to) return;
  for (int y = std::max(0, -mask.y); y < mask.height && mask.y + y < height_; y++) {
    BlendRow(mask.x + from, mask.y + y, &mask.data[static_cast<size_t>(y) * mask.width + from],
             to - from, color);
  }
}

void Canvas::Fill(const Path& path, Color color) {
  Rasterizer raster(0, 0, width_, height_);
  for (const auto& [line, closed] : path.Flatten(matrix)) raster.Add(line);
  raster.Run([&](int y, int x, const uint8_t* coverage, int count) {
    BlendRow(x, y, coverage, count, color);
  });
}

void Canvas::Fill(const Path& path, const Shader& shader) {
  const float area = matrix.a * matrix.d - matrix.b * matrix.c;
  if (area == 0) return;
  Rasterizer raster(0, 0, width_, height_);
  for (const auto& [line, closed] : path.Flatten(matrix)) raster.Add(line);
  raster.Run([&](int y, int x, const uint8_t* coverage, int count) {
    for (int i = 0; i < count; i++) {
      const float px = x + i + .5f - matrix.e;
      const float py = y + .5f - matrix.f;
      BlendRow(
          x + i, y, coverage + i, 1,
          shader((matrix.d * px - matrix.c * py) / area, (matrix.a * py - matrix.b * px) / area));
    }
  });
}

void Canvas::Stroke(const Path& path, float width, Color color, bool round) {
  const float pixels = width * matrix.scale();
  if (pixels <= 0) return;
  Rasterizer raster(0, 0, width_, height_);
  for (const auto& [line, closed] : path.Flatten(matrix)) {
    AddLine(raster, line, closed, pixels, round);
  }
  raster.Run([&](int y, int x, const uint8_t* coverage, int count) {
    BlendRow(x, y, coverage, count, color);
  });
}

void Canvas::Text(Letters& letters, Font font, std::string_view text, float x, float y, float size,
                  Color color, Align align, float spacing) {
  const float scale = matrix.scale();
  const float pixels = size * scale;
  if (align != Align::LEFT) {
    // As browsers do, the space behind the last letter counts.
    const float width = letters.Width(font, text, size, spacing);
    x -= align == Align::CENTER ? width / 2 : width;
  }
  const Vec start = matrix * Vec{ x, y };
  const int base = lroundf(start.y);
  float at = start.x;
  for (size_t i = 0; i < text.size();) {
    const uint32_t code = NextCode(text, &i);
    const Letters::Letter* letter = letters.Find(font, code);
    if (letter == nullptr) continue;
    const int quarters = lroundf(at * 4);
    const int whole = quarters >> 2;
    if (!letter->path.empty() && whole < width_) {
      const Mask& drawn = letters.Draw(font, code, pixels, quarters & 3);
      const int from = std::max(0, -(drawn.x + whole));
      const int to = std::min(drawn.width, width_ - drawn.x - whole);
      for (int row = std::max(0, -(drawn.y + base));
           from < to && row < drawn.height && drawn.y + base + row < height_; row++) {
        BlendRow(drawn.x + whole + from, drawn.y + base + row,
                 &drawn.data[static_cast<size_t>(row) * drawn.width + from], to - from, color);
      }
    }
    at += letter->width * pixels + spacing * scale;
  }
}

void Canvas::Draw(const Canvas& other, int x, int y, float alpha) {
  const int from = std::max(0, -x);
  const int to = std::min(other.width_, width_ - x);
  const int strength = lroundf(std::clamp(alpha, 0.f, 1.f) * 256);
  for (int row = std::max(0, -y); from < to && row < other.height_ && y + row < height_; row++) {
    const uint8_t* source = other.pixel(from, row);
    uint8_t* target = pixel(x + from, y + row);
    if (strength == 256) {
      for (int i = from; i < to; i++, source += 4, target += 4) {
        const int rest = 255 - source[3];
        if (rest == 255) continue;
        if (rest == 0) {
          memcpy(target, source, 4);
          continue;
        }
        for (int k = 0; k < 4; k++) target[k] = source[k] + (target[k] * rest + 127) / 255;
      }
    } else {
      for (int i = from; i < to; i++, source += 4, target += 4) {
        const int rest = 255 * 256 - source[3] * strength;
        for (int k = 0; k < 4; k++) {
          target[k] = (source[k] * strength * 255 + target[k] * rest + 32640) / (255 * 256);
        }
      }
    }
  }
}

void Canvas::Clip(const Path& path) {
  Rasterizer raster(0, 0, width_, height_);
  for (const auto& [line, closed] : path.Flatten(matrix)) raster.Add(line);
  std::vector<uint8_t> keep(static_cast<size_t>(width_) * height_);
  raster.Run([&](int y, int x, const uint8_t* coverage, int count) {
    memcpy(&keep[static_cast<size_t>(y) * width_ + x], coverage, count);
  });
  for (int y = 0; y < height_; y++) {
    uint8_t* to = pixel(0, y);
    for (int x = 0; x < width_; x++, to += 4) {
      const int share = keep[static_cast<size_t>(y) * width_ + x];
      if (share == 255) continue;
      for (int k = 0; k < 4; k++) to[k] = (to[k] * share + 127) / 255;
    }
  }
}

}  // namespace lineage_enhanced
