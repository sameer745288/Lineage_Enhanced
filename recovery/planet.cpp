/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#include "planet.h"

#include <math.h>
#include <stdlib.h>

#include <algorithm>
#include <array>
#include <string>

namespace lineage_enhanced {

namespace {

constexpr float kPi = 3.14159265f;
constexpr float kWidth = 352;
constexpr float kHeight = 212;
constexpr float kRadiusX = 100;
constexpr float kRadiusY = 94;
constexpr float kTilt = -24;
constexpr float kOrbitX = 152;
constexpr float kOrbitY = 30.4f;

// From light to dark.
constexpr Color kTones[] = { 0xd0f3f5, 0xa6dfe4, 0x8acbd3, 0x71b7c1, 0x579fa9,
                             0x408691, 0x2e707b, 0x195560, 0x103e49 };
constexpr Color kLight = kTones[0];
constexpr Color kDark = kTones[8];

Color Alpha(Color color, float alpha) {
  color.alpha = alpha;
  return color;
}

struct Stop {
  float at;
  Color color;
};

Color Gradient(std::initializer_list<Stop> stops, float at) {
  const Stop* before = stops.begin();
  for (const Stop& stop : stops) {
    if (at < stop.at) {
      const float part = before == &stop ? 0 : (at - before->at) / (stop.at - before->at);
      const auto mix = [part](float a, float b) { return a + (b - a) * part; };
      Color color;
      color.r = lroundf(mix(before->color.r, stop.color.r));
      color.g = lroundf(mix(before->color.g, stop.color.g));
      color.b = lroundf(mix(before->color.b, stop.color.b));
      color.alpha = mix(before->color.alpha, stop.color.alpha);
      return color;
    }
    before = &stop;
  }
  return before->color;
}

// Half of the way is in front of the planet, from the left to the right, and half behind it.
Vec OrbitPoint(float angle) {
  return { -kOrbitX * cosf(angle), kOrbitY * sinf(angle) };
}

Path OrbitPath(float from, float to) {
  Path path;
  if (to <= from) return path;
  path.MoveTo(OrbitPoint(from));
  path.ArcTo(kOrbitX, kOrbitY, 0, false, false, OrbitPoint(to));
  return path;
}

// The angle after a part of the way, so that the moon is always equally fast.
float OrbitAngle(float turn) {
  constexpr int kSteps = 720;
  static const std::array<float, kSteps + 1> way = [] {
    std::array<float, kSteps + 1> way{};
    for (int i = 1; i <= kSteps; i++) {
      const float angle = (i - .5f) * kPi / kSteps;
      way[i] = way[i - 1] + hypotf(kOrbitX * sinf(angle), kOrbitY * cosf(angle));
    }
    return way;
  }();
  const float halves = std::clamp(turn, 0.f, 1.f) * 2;
  const float goal = (halves - floorf(halves)) * way[kSteps];
  const int step = std::max<int>(1, std::lower_bound(way.begin(), way.end(), goal) - way.begin());
  return kPi * (floorf(halves) +
                (step - 1 + (goal - way[step - 1]) / (way[step] - way[step - 1])) / kSteps);
}

void DrawMoon(Canvas& canvas, Vec at) {
  canvas.Fill(Path::Ellipse(at.x, at.y, 14, 14), [at](float x, float y) {
    return Gradient({ { 0, Alpha(kLight, .7f) }, { 1, Alpha(kTones[2], 0) } },
                    hypotf(x - at.x, y - at.y) / 14);
  });
  const Path body = Path::Ellipse(at.x, at.y, 6.7f, 6.7f);
  canvas.Fill(body, kTones[1]);
  canvas.Stroke(body, 2.1f, kDark);
  canvas.Fill(Path::Ellipse(at.x, at.y, 3.5f, 3.5f), kLight);
}

// The part of the way in front of the planet or behind it, up to the moon.
void DrawTrail(Canvas& canvas, float angle, bool behind, bool progress) {
  const float from = behind ? kPi : 0;
  const float to = std::min(angle, from + kPi);
  if (progress) {
    const Path way = OrbitPath(from, to);
    canvas.Stroke(way, 6.8f, Alpha(kDark, .64f));
    canvas.Stroke(way, 3.5f, kTones[1]);
  }
  const Path tail = OrbitPath(std::max(from, angle - .84f), to);
  canvas.Stroke(tail, 6.8f, Alpha(kDark, .7f));
  canvas.Stroke(tail, 3.7f, kTones[2]);
  canvas.Stroke(OrbitPath(std::max(from, angle - .33f), to), 2.4f, kLight);
  if (behind == (angle > kPi)) DrawMoon(canvas, OrbitPoint(angle));
}

// Where the moon is while the planet hides it.
void DrawEcho(Canvas& canvas, float angle, bool progress) {
  if (progress) {
    const Path way = OrbitPath(kPi, angle);
    canvas.Stroke(way, 4.5f, Alpha(kDark, .55f));
    // A dotted line: 1 on, 4 off.
    float walked = 0;
    Vec last = OrbitPoint(kPi);
    Path dots;
    for (float a = kPi; a < angle; a += .002f) {
      const Vec point = OrbitPoint(a);
      const float before = fmodf(walked, 5);
      walked += hypotf(point.x - last.x, point.y - last.y);
      const float now = fmodf(walked, 5);
      if (a == kPi || now < before) {
        dots.MoveTo(point);
      } else if (now <= 1) {
        dots.LineTo(point);
      }
      last = point;
    }
    canvas.Stroke(dots, 2, Alpha(kLight, .86f));
  }
  const Vec at = OrbitPoint(angle);
  const Path body = Path::Ellipse(at.x, at.y, 6.7f, 6.7f);
  canvas.Fill(body, Alpha(kDark, .75f));
  canvas.Stroke(body, 2.1f, kDark);
  canvas.Stroke(Path::Ellipse(at.x, at.y, 5.6f, 5.6f), 1.9f, kLight);
  canvas.Fill(Path::Ellipse(at.x, at.y, 1.9f, 1.9f), kLight);
}

}  // namespace

bool Planet::Load(std::string_view data) {
  // The red spot has its own place on the planet.
  const Matrix spot = Matrix::Translate(-38, 42) * Matrix::Rotate(4);
  while (!data.empty()) {
    const size_t end = data.find('\n');
    const std::string line(data.substr(0, end));
    data.remove_prefix(end == std::string_view::npos ? data.size() : end + 1);
    if (line.size() < 2) continue;

    char* at;
    const long tone = strtol(line.c_str() + 1, &at, 10);
    if (tone < 0 || tone >= static_cast<long>(std::size(kTones))) return false;
    Shape shape;
    shape.color = Alpha(kTones[tone], strtof(at, &at));
    shape.width = strtof(at, &at);
    shape.round = strtol(at, &at, 10) == 1;
    shape.path = Path(at);
    if (shape.path.empty()) return false;
    switch (line[0]) {
      case 'r':
        rear_.push_back(std::move(shape));
        break;
      case 'p':
        surface_.push_back(std::move(shape));
        break;
      case 's':
        shape.path.Transform(spot);
        surface_.push_back(std::move(shape));
        break;
      case 'f':
        front_.push_back(std::move(shape));
        break;
      default:
        return false;
    }
  }
  return !rear_.empty() && !surface_.empty() && !front_.empty();
}

const Planet::Picture& Planet::Get(float scale, bool blue_first, bool layers) {
  for (const Picture& picture : pictures_) {
    if (picture.scale == scale && picture.blue_first == blue_first && picture.layers == layers) {
      return picture;
    }
  }

  const int width = 2 * static_cast<int>(ceilf(kWidth / 2 * scale));
  const int height = 2 * static_cast<int>(ceilf(kHeight / 2 * scale));
  const Matrix matrix =
      Matrix::Translate(width / 2.f, height / 2.f) * Matrix::Scale(scale) * Matrix::Rotate(kTilt);
  const auto part = [&] {
    Canvas canvas(width, height);
    canvas.set_blue_first(blue_first);
    canvas.matrix = matrix;
    return canvas;
  };
  const auto draw = [](Canvas& canvas, const std::vector<Shape>& shapes) {
    for (const Shape& shape : shapes) {
      if (shape.width > 0) {
        canvas.Stroke(shape.path, shape.width, shape.color, shape.round);
      } else {
        canvas.Fill(shape.path, shape.color);
      }
    }
  };

  Canvas rear = part();
  draw(rear, rear_);

  Canvas surface = part();
  const Path outline = Path::Ellipse(0, 0, kRadiusX, kRadiusY);
  // A bit larger, and then cut. This way the edge is smooth.
  const Path cover = Path::Ellipse(0, 0, kRadiusX + 2, kRadiusY + 2);
  surface.Fill(cover, kTones[3]);
  draw(surface, surface_);
  surface.Fill(cover, [](float, float y) {
    constexpr Color color = 0x102832;
    return Gradient({ { 0, Alpha(color, .3f) },
                      { .28f, Alpha(color, 0) },
                      { .75f, Alpha(color, 0) },
                      { 1, Alpha(color, .32f) } },
                    (y + kRadiusY) / (2 * kRadiusY));
  });
  // The light comes from the top left.
  surface.Fill(cover, [](float x, float y) {
    constexpr Color white = 0xffffff;
    constexpr Color shade = 0x071c24;
    return Gradient(
        { { 0, Alpha(white, .13f) },
          { .48f, Alpha(white, 0) },
          { .78f, Alpha(shade, .08f) },
          { .94f, Alpha(shade, .24f) },
          { 1, Alpha(shade, .38f) } },
        hypotf((x + kRadiusX) / (2 * kRadiusX) - .32f, (y + kRadiusY) / (2 * kRadiusY) - .3f) /
            .73f);
  });
  surface.Clip(outline);

  Picture picture{ scale, blue_first, layers, {} };
  if (layers) {
    Canvas front = part();
    draw(front, front_);
    picture.parts.push_back(std::move(rear));
    picture.parts.push_back(std::move(surface));
    picture.parts.push_back(std::move(front));
  } else {
    rear.Draw(surface, 0, 0);
    draw(rear, front_);
    picture.parts.push_back(std::move(rear));
  }
  if (pictures_.size() >= 4) pictures_.pop_back();
  pictures_.push_front(std::move(picture));
  return pictures_.front();
}

void Planet::Draw(Canvas& canvas, float x, float y, float scale, const Orbit& orbit) {
  const Vec center = canvas.matrix * Vec{ x, y };
  const float pixels = scale * canvas.matrix.scale();
  const Picture& picture = Get(pixels, canvas.blue_first(), orbit.type != Orbit::NONE);
  const int middle_x = lroundf(center.x);
  const int middle_y = lroundf(center.y);
  const int left = middle_x - picture.parts[0].width() / 2;
  const int top = middle_y - picture.parts[0].height() / 2;
  canvas.Draw(picture.parts[0], left, top);
  if (orbit.type == Orbit::NONE) return;

  const float angle = OrbitAngle(orbit.turn);
  const bool progress = orbit.type == Orbit::PROGRESS;
  const Matrix before = canvas.matrix;
  canvas.matrix =
      Matrix::Translate(middle_x, middle_y) * Matrix::Scale(pixels) * Matrix::Rotate(kTilt);
  if (angle > kPi) DrawTrail(canvas, angle, true, progress);
  canvas.Draw(picture.parts[1], left, top);
  if (angle > kPi) {
    Canvas echo(picture.parts[1].width(), picture.parts[1].height());
    echo.set_blue_first(canvas.blue_first());
    echo.matrix = Matrix::Translate(echo.width() / 2.f, echo.height() / 2.f) *
                  Matrix::Scale(pixels) * Matrix::Rotate(kTilt);
    DrawEcho(echo, angle, progress);
    echo.Clip(Path::Ellipse(0, 0, kRadiusX, kRadiusY));
    canvas.Draw(echo, left, top);
  }
  canvas.Draw(picture.parts[2], left, top);
  DrawTrail(canvas, angle, false, progress);
  canvas.matrix = before;
}

}  // namespace lineage_enhanced
