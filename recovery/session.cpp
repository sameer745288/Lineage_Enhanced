/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#include "session.h"

#include <ctype.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>

#include <algorithm>

namespace lineage_enhanced {

namespace {

constexpr size_t kMaxLines = 400;

// See InstallResult in install/install.h.
constexpr int kInstallSuccess = 0;
constexpr int kInstallNone = 3;
constexpr int kInstallSkipped = 4;

bool Contains(std::string_view text, std::string_view part) {
  return text.find(part) != std::string_view::npos;
}

// The number after this text, or -1.
int NumberAfter(std::string_view line, std::string_view text) {
  const size_t at = line.find(text);
  if (at == std::string_view::npos) return -1;
  const std::string rest(line.substr(at + text.size()));
  return rest.empty() || rest[0] < '0' || rest[0] > '9' ? -1 : atoi(rest.c_str());
}

}  // namespace

void Session::Print(std::string_view text, double now) {
  while (!text.empty()) {
    const size_t end = text.find('\n');
    std::string_view line = text.substr(0, end);
    while (!line.empty() && isspace(static_cast<uint8_t>(line.back()))) line.remove_suffix(1);
    while (!line.empty() && isspace(static_cast<uint8_t>(line.front()))) line.remove_prefix(1);
    if (!line.empty()) Read(line, now);
    if (end == std::string_view::npos) break;
    text.remove_prefix(end + 1);
  }
}

void Session::Read(std::string_view line, double now) {
  if (line.starts_with("Now send the package you want to apply")) {
    Start(SIDELOAD, now);
    Add("ADB sideload enabled", now);
    return;
  }
  // The page shows the command itself.
  if (line.starts_with("to the device with \"adb sideload")) return;
  if (line.starts_with("Waiting for rescue commands")) {
    Start(RESCUE, now);
    Add(line, now);
    return;
  }
  if (line.starts_with("-- ")) {
    line.remove_prefix(3);
    Start(line.starts_with("Wiping") ? WIPE : INSTALL, now);
    Add(line, now);
    busy_ = true;
    return;
  }

  Add(line, now);
  busy_ = true;
  if (line.starts_with("Finding update package")) {
    step_ = "Receiving package";
    result_ = RUNNING;
  } else if (line.starts_with("Verifying update package")) {
    step_ = "Verifying update";
  } else if (line.starts_with("Installing update")) {
    step_ = "Installing update";
  }

  Result result = RUNNING;
  const int status = std::max(NumberAfter(line, "Install completed with status "),
                              NumberAfter(line, "Install from ADB complete (status: "));
  if (status >= 0) {
    if (task_ == NONE) task_ = INSTALL;
    result = status == kInstallSuccess                             ? DONE
             : status == kInstallNone || status == kInstallSkipped ? CANCELLED
                                                                   : FAILED;
  } else if (Contains(line, " wipe complete")) {
    if (task_ == NONE) task_ = WIPE;
    result = DONE;
  } else if (Contains(line, " wipe failed")) {
    if (task_ == NONE) task_ = WIPE;
    result = FAILED;
  } else if (line.starts_with("Installation aborted") && result_ == RUNNING) {
    if (task_ == NONE) task_ = INSTALL;
    result = FAILED;
  }
  if (result != RUNNING) {
    result_ = result;
    result_number_ = count_ - 1;
  }
}

void Session::Start(Task task, double now) {
  lines_.clear();
  task_ = task;
  result_ = RUNNING;
  busy_ = false;
  step_.clear();
  start_ = now;
}

void Session::Add(std::string_view text, double now) {
  if (lines_.empty() && task_ == NONE) start_ = now;
  if (lines_.size() >= kMaxLines) lines_.erase(lines_.begin(), lines_.begin() + kMaxLines / 4);
  lines_.push_back({ now, std::string(text) });
  count_++;
}

void Session::Connect(double now) {
  if ((task_ == SIDELOAD || task_ == RESCUE) && !busy_ && lines_.size() == 1) {
    Add("USB host connected", now);
  }
}

void Session::CloseMenu() {
  closed_ = count_;
}

void Session::EndTask() {
  if (result_ == RUNNING) task_ = NONE;
}

std::string Session::News() const {
  return count_ > closed_ && !lines_.empty() ? lines_.back().text : "";
}

std::string Session::Time(const Line& line) const {
  const int seconds = std::clamp(line.time - start_, 0., 5999.);
  char text[16];
  snprintf(text, sizeof(text), "%02d:%02d", seconds / 60, seconds % 60);
  return text;
}

}  // namespace lineage_enhanced
