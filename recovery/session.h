/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <string>
#include <string_view>
#include <vector>

namespace lineage_enhanced {

// Follows what recovery prints, to know what it is doing. A session is one task, such as a
// sideload.
class Session {
 public:
  enum Task { NONE, SIDELOAD, RESCUE, INSTALL, WIPE };
  enum Result { RUNNING, DONE, FAILED, CANCELLED };

  struct Line {
    double time;
    std::string text;
  };

  void Print(std::string_view text, double now);

  // A computer was connected during a sideload.
  void Connect(double now);

  // A menu was closed. What is printed from now on is new.
  void CloseMenu();
  // A menu opens which is not a question of the task, so the task is over.
  void EndTask();

  Task task() const {
    return task_;
  }
  Result result() const {
    return result_;
  }
  // If the result came after the last menu.
  bool IsResultNew() const {
    return result_ != RUNNING && result_number_ >= closed_;
  }
  // If nothing happened yet.
  bool IsWaiting() const {
    return !busy_;
  }
  // What the task does now. Empty if this is not known.
  const std::string& step() const {
    return step_;
  }
  const std::vector<Line>& lines() const {
    return lines_;
  }
  // The last line since the last menu, or nothing.
  std::string News() const;

  // Minutes and seconds since the start of the task.
  std::string Time(const Line& line) const;

 private:
  void Start(Task task, double now);
  void Add(std::string_view text, double now);
  void Read(std::string_view line, double now);

  Task task_ = NONE;
  Result result_ = RUNNING;
  bool busy_ = false;
  std::string step_;
  double start_ = 0;
  std::vector<Line> lines_;
  // Lines count from the start of recovery here, as old ones are removed.
  size_t count_ = 0;
  size_t closed_ = 0;
  size_t result_number_ = 0;
};

}  // namespace lineage_enhanced
