/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

#include <ctype.h>
#include <fcntl.h>
#include <linux/input.h>
#include <math.h>
#include <stdarg.h>
#include <stdio.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <utility>
#include <vector>

#include <android-base/properties.h>
#include <android-base/stringprintf.h>

#include "minui/minui.h"
#include "recovery_ui/device.h"
#include "recovery_ui/screen_ui.h"

#include "canvas.h"
#include "pages.h"
#include "recovery_artwork.h"
#include "session.h"

using android::base::GetProperty;

namespace lineage_enhanced {

namespace {

double Now() {
  const auto time = std::chrono::steady_clock::now().time_since_epoch();
  return std::chrono::duration<double>(time).count();
}

std::string Trim(const std::string& text) {
  const size_t start = text.find_first_not_of(' ');
  return start == std::string::npos ? ""
                                    : text.substr(start, text.find_last_not_of(' ') - start + 1);
}

std::string FileName(const std::string& path) {
  const size_t slash = path.find_last_of('/');
  return slash == std::string::npos || slash + 1 == path.size() ? path : path.substr(slash + 1);
}

// If a computer talks to the phone. A charger does not count.
bool IsComputerConnected() {
  const int fd = open("/sys/class/android_usb/android0/state", O_RDONLY | O_CLOEXEC);
  if (fd < 0) return false;
  char first = 0;
  const bool connected = TEMP_FAILURE_RETRY(read(fd, &first, 1)) == 1 && first == 'C';
  close(fd);
  return connected;
}

// The rows of a menu. Recovery counts its items from 0. Below them is a row to go back, with the
// number -1, if the menu has no such item itself.
class RowMenu : public Menu {
 public:
  RowMenu(const std::vector<std::string>& headers, const std::vector<std::string>& items,
          size_t initial_selection, const DrawInterface& draw_funcs)
      : Menu(std::min(initial_selection, items.size() - 1), draw_funcs), headers_(headers) {
    for (const std::string& item : items) items_.push_back(Trim(item));
    const bool leaves = std::any_of(items_.begin(), items_.end(), [](const std::string& item) {
      return item == "Back" || item == "Cancel" || item == "No" || item == "../";
    });
    back_ = !headers_.empty() && !leaves;
  }

  int Select(int sel) override {
    const int count = items_.size();
    if (back_ && (sel == -1 || sel == count)) {
      selection_ = -1;
    } else if (sel < 0) {
      selection_ = count - 1;
    } else {
      selection_ = sel < count ? sel : back_ ? count - 1 : 0;
    }
    ShowSelection();
    return selection_;
  }

  int SelectVisible(int relative_sel) override {
    return Select(first_ + relative_sel);
  }

  int Scroll(int updown) override {
    const int last = static_cast<int>(RowCount()) - static_cast<int>(visible_);
    first_ = std::clamp<int>(static_cast<int>(first_) + updown, 0, std::max(0, last));
    const size_t row = std::clamp(SelectedRow(), first_, first_ + visible_ - 1);
    selection_ = row < items_.size() ? static_cast<int>(row) : -1;
    return selection_;
  }

  // The pages draw the menu.
  int DrawHeader(int, int) const override {
    return 0;
  }
  int DrawItems(int, int, int, bool) const override {
    return 0;
  }

  size_t ItemsCount() const override {
    return items_.size();
  }

  bool IsMain() const override {
    return headers_.empty();
  }

  void SetMenuHeight(int) override {}

  void SetVisibleRows(size_t visible) {
    visible_ = std::clamp<size_t>(visible, 1, RowCount());
    ShowSelection();
  }

  const std::vector<std::string>& headers() const {
    return headers_;
  }
  const std::vector<std::string>& items() const {
    return items_;
  }
  bool has_back() const {
    return back_;
  }
  size_t first() const {
    return first_;
  }
  size_t RowCount() const {
    return items_.size() + (back_ ? 1 : 0);
  }
  size_t SelectedRow() const {
    return selection_ < 0 ? items_.size() : selection_;
  }

 private:
  void ShowSelection() {
    const size_t row = SelectedRow();
    if (row < first_) first_ = row;
    if (row >= first_ + visible_) first_ = row - visible_ + 1;
    first_ = std::min(first_, RowCount() - visible_);
  }

  std::vector<std::string> headers_;
  std::vector<std::string> items_;
  bool back_ = false;
  size_t first_ = 0;
  size_t visible_ = 1;
};

bool IsSideload(const RowMenu& menu) {
  return !menu.headers().empty() &&
         (menu.headers()[0] == "ADB Sideload" || menu.headers()[0] == "Rescue mode");
}

Row MakeRow(const std::string& item, bool danger) {
  struct Known {
    std::string_view item;
    const char* icon;
    bool danger = false;
    bool warning = false;
    std::string_view label = {};
  };
  static constexpr Known kKnown[] = {
    { "Reboot system now", "reboot" },
    { "Apply update", "update" },
    { "Factory reset", "trash", false, true },
    { "Advanced", "tune" },
    { "Enter fastboot", "slot", false, false, "Enter fastbootd" },
    { "Enter recovery", "back" },
    { "Reboot to bootloader", "terminal" },
    { "Reboot to recovery", "reboot" },
    { "Mount/unmount system", "folder" },
    { "View recovery logs", "log" },
    { "Enable ADB", "usb" },
    { "Run graphics test", "tune" },
    { "Run locale test", "tune" },
    { "Enter rescue", "warn" },
    { "Power off", "poweroff" },
    { "Format data/factory reset", "trash", true, false, "Format data / factory reset" },
    { "Format cache partition", "trash", true },
    { "Format system partition", "trash", true },
    { "Format data", "trash", true },
    { "Factory data reset", "trash", true },
    { "Apply from ADB", "usb" },
    { "Try again", "reboot" },
    { "Back", "back" },
    { "Cancel", "back" },
    { "No", "back" },
    { "../", "back", false, false, "Back" },
  };
  for (const Known& known : kKnown) {
    if (item != known.item) continue;
    return { std::string(known.label.empty() ? known.item : known.label), known.icon, known.danger,
             known.warning };
  }
  if (item == "Yes" || item == "Continue") return { item, danger ? "warn" : "check", danger };
  if (item.starts_with("Choose from ") || item.ends_with("/")) return { item, "folder" };
  if (item.ends_with(".zip")) return { item, "update" };
  if (item.starts_with("/")) return { FileName(item), "log" };
  // The question after a failed update.
  if (item.starts_with("Reboot")) return { item, "reboot", danger };
  return { item, "right", danger };
}

// The questions of recovery are written for a plain list. This finds a title for each.
void DescribeMenu(const std::vector<std::string>& headers, Page* page) {
  struct Known {
    std::string_view header;
    const char* title;
    std::vector<std::string> text;
    Tone tone = Tone::NORMAL;
  };
  static const std::vector<Known> kKnown = {
    { "Advanced options", "Advanced", { "Recovery tools and restart options" } },
    { "Apply update", "Apply update", { "Choose an update source." } },
    { "Factory reset",
      "Factory reset",
      { "Choose what to erase.", "Recovery asks again before it starts." },
      Tone::BAD },
    { "Format user data?",
      "Erase all user data?",
      { "This includes internal storage.", "This cannot be undone." },
      Tone::BAD },
    { "Select file to view", "Recovery logs", { "Choose a log to read." } },
  };
  for (const Known& known : kKnown) {
    if (headers[0] != known.header) continue;
    page->title = known.title;
    page->text = known.text;
    page->tone = known.tone;
    return;
  }

  std::string title = Trim(headers[0]);
  std::vector<std::string> text;
  if (title.starts_with("WARNING: ")) {
    title.erase(0, 9);
    page->tone = Tone::WARNING;
  }
  // Only the first sentence is the title.
  const size_t end = title.find(". ");
  if (end != std::string::npos) {
    text.push_back(Trim(title.substr(end + 1)));
    title.erase(end);
  } else if (title.ends_with(".") || title.ends_with(":")) {
    title.pop_back();
  }
  if (title == "To install additional packages, you need to reboot recovery first") {
    text.push_back("To install more packages, recovery has to restart first.");
    title = "Reboot to recovery now?";
  } else {
    for (size_t i = 1; i < headers.size(); i++) {
      std::string line = Trim(headers[i]);
      if (line.starts_with("THIS CAN NOT BE UNDONE") || line.starts_with("THIS CANNOT BE UNDONE")) {
        line = "This cannot be undone.";
        page->tone = Tone::BAD;
      }
      if (!line.empty() && line != "Reason:") text.push_back(std::move(line));
    }
  }
  for (const char* word : { "Can't load", "failed", "downgrade" }) {
    if (title.find(word) != std::string::npos) page->tone = Tone::WARNING;
  }
  page->title = std::move(title);
  page->text = std::move(text);
}

// If a message of recovery is good or bad.
Tone TextTone(const std::string& text) {
  for (const char* word : { "ERROR", "failed", "Failed", "Unable", "Could not", "not enough" }) {
    if (text.find(word) != std::string::npos) return Tone::BAD;
  }
  return text.ends_with(" complete.") ? Tone::GOOD : Tone::NORMAL;
}

}  // namespace

// Recovery, fastbootd and the sideload with the design of this ROM. What they do is not changed:
// this only draws, and passes on touches. If it cannot start, the screens of LineageOS are used.
class EnhancedRecoveryUI : public ScreenRecoveryUI {
 public:
  ~EnhancedRecoveryUI() override {
    {
      // The other threads end later than this part of the object.
      std::lock_guard<std::mutex> lock(updateMutex);
      ready_ = false;
    }
    {
      std::lock_guard<std::mutex> lock(watch_mutex_);
      watch_stopped_ = true;
    }
    watch_changed_.notify_all();
    if (watch_thread_.joinable()) watch_thread_.join();
  }

  // How far to swipe for one row, or for one page of a file.
  int MenuItemHeight() const override {
    if (!ready_) return ScreenRecoveryUI::MenuItemHeight();
    return reading_ ? ScreenHeight() / 4 : pages_.RowDistance();
  }

  // Files have keys on the screen too, but only look at real ones.
  InputEvent WaitInputEvent() override {
    const InputEvent event = ScreenRecoveryUI::WaitInputEvent();
    if (!ready_ || !reading_ || event.type() != EventType::TOUCH) return event;
    std::lock_guard<std::mutex> lock(updateMutex);
    switch (FindTarget(event.pos())) {
      case Pages::BACK:
        return InputEvent(KEY_BACK);
      case Pages::UP:
        return InputEvent(KEY_VOLUMEUP);
      case Pages::DOWN:
        return InputEvent(KEY_VOLUMEDOWN);
      case Pages::POWER:
        return InputEvent(KEY_POWER);
      default:
        return event;
    }
  }

  using ScreenRecoveryUI::ShowFile;
  void ShowFile(const std::string& filename) override {
    {
      std::lock_guard<std::mutex> lock(updateMutex);
      file_name_ = FileName(filename);
    }
    reading_ = true;
    ScreenRecoveryUI::ShowFile(filename);
    reading_ = false;
  }

  using ScreenRecoveryUI::ShowMenu;

 protected:
  bool InitTextParams() override {
    if (!ScreenRecoveryUI::InitTextParams()) return false;
    ready_ = Prepare();
    if (ready_) {
      text_rows_ = Pages::kFileRows;
      text_cols_ = Pages::kFileColumns;
      watch_thread_ = std::thread(&EnhancedRecoveryUI::WatchConnection, this);
    } else {
      printf("The enhanced screens do not work on this display\n");
    }
    return true;
  }

  std::unique_ptr<Menu> CreateMenu(const GRSurface* graphic_header,
                                   const std::vector<const GRSurface*>& graphic_items,
                                   const std::vector<std::string>& text_headers,
                                   const std::vector<std::string>& text_items,
                                   size_t initial_selection) const override {
    if (ready_) return CreateMenu(text_headers, text_items, initial_selection);
    return ScreenRecoveryUI::CreateMenu(graphic_header, graphic_items, text_headers, text_items,
                                        initial_selection);
  }

  std::unique_ptr<Menu> CreateMenu(const std::vector<std::string>& text_headers,
                                   const std::vector<std::string>& text_items,
                                   size_t initial_selection) const override {
    if (ready_ && !text_items.empty()) {
      return std::make_unique<RowMenu>(text_headers, text_items, initial_selection, *this);
    }
    return ScreenRecoveryUI::CreateMenu(text_headers, text_items, initial_selection);
  }

  size_t ShowMenu(std::unique_ptr<Menu>&& menu, bool menu_only,
                  const std::function<int(int, bool)>& key_handler, bool refreshable) override {
    if (ready_) {
      std::lock_guard<std::mutex> lock(updateMutex);
      // Questions belong to the task which asks them.
      if (!menu_only) session_.EndTask();
      // Messages from the start are in the log. They would hide the name.
      if (!menu_seen_ && !session_.IsResultNew()) session_.CloseMenu();
      menu_seen_ = true;
      expanded_ = false;
    }
    const size_t chosen =
        ScreenRecoveryUI::ShowMenu(std::move(menu), menu_only, key_handler, refreshable);
    if (ready_) {
      std::lock_guard<std::mutex> lock(updateMutex);
      session_.CloseMenu();
      expanded_ = false;
    }
    return chosen;
  }

  using ScreenRecoveryUI::SelectMenu;
  int SelectMenu(const Point& point) override {
    if (!ready_) return ScreenRecoveryUI::SelectMenu(point);
    std::lock_guard<std::mutex> lock(updateMutex);
    if (!menu_) return Device::kNoAction;
    RowMenu* menu = static_cast<RowMenu*>(menu_.get());
    const int target = FindTarget(point);
    if (target >= 0) {
      menu->Select(static_cast<size_t>(target) < menu->items().size() ? target : -1);
      update_screen_locked();
      return menu->selection() < 0 ? Device::kGoBack : menu->selection();
    }
    switch (target) {
      case Pages::BACK:
        if (!expanded_) return Device::kGoBack;
        [[fallthrough]];
      case Pages::EXPAND:
        expanded_ = !expanded_;
        update_screen_locked();
        return Device::kNoAction;
      case Pages::UP:
        return Device::kHighlightUp;
      case Pages::DOWN:
        return Device::kHighlightDown;
      case Pages::POWER:
        return Device::kInvokeItem;
      default:
        return Device::kNoAction;
    }
  }

  void PrintV(const char* fmt, bool copy_to_stdout, va_list ap) override {
    if (ready_) {
      std::string text;
      va_list copy;
      va_copy(copy, ap);
      android::base::StringAppendV(&text, fmt, copy);
      va_end(copy);
      std::lock_guard<std::mutex> lock(updateMutex);
      if (text_ != file_viewer_text_) {
        session_.Print(text, Now());
        // The connection starts over with a sideload.
        if (session_.IsWaiting()) connected_ = false;
      }
    }
    ScreenRecoveryUI::PrintV(fmt, copy_to_stdout, ap);
  }

  void draw_screen_locked() override {
    if (!ready_) {
      ScreenRecoveryUI::draw_screen_locked();
      return;
    }
    Page page = MakePage();
    if (menu_) {
      RowMenu* menu = static_cast<RowMenu*>(menu_.get());
      menu->SetVisibleRows(pages_.VisibleRows(page));
      page.first = menu->first();
    }
    drawn_orbit_ = page.orbit;
    drawn_type_ = page.type;
    pages_.Draw(*canvas_, page);

    if (gr_overscan_offset_x() != 0 || gr_overscan_offset_y() != 0) {
      gr_color(0, 0, 0, 255);
      gr_clear();
    }
    DrawSurface(surface_.get(), 0, 0, surface_->width, surface_->height, 0, 0);
    if (const GRSurface* text = TranslatedText(); page.type == Page::PROGRESS && text != nullptr) {
      gr_color(0xe6, 0xef, 0xf0, 255);
      DrawTextIcon((ScreenWidth() - static_cast<int>(text->width)) / 2,
                   ScreenHeight() * (page.orbit.type == Orbit::PROGRESS ? 60 : 54) / 100, text);
    }
  }

  void update_progress_locked() override {
    if (!ready_) {
      ScreenRecoveryUI::update_progress_locked();
      return;
    }
    // This comes many times a second. Only draw what looks different.
    const Orbit orbit = MakeOrbit();
    if (drawn_type_ >= 0 && orbit.type == drawn_orbit_.type &&
        lroundf(orbit.turn * 500) == lroundf(drawn_orbit_.turn * 500)) {
      return;
    }
    update_screen_locked();
  }

 private:
  bool Prepare() {
    const int width = ScreenWidth();
    const int height = ScreenHeight();
    if (width <= 0 || height < width * 3 / 2) return false;
    bool blue_first;
    switch (gr_pixel_format()) {
      case PixelFormat::RGBX:
      case PixelFormat::RGBA:
        blue_first = false;
        break;
      case PixelFormat::ARGB:
      case PixelFormat::BGRA:
      case PixelFormat::BGRX:
        blue_first = true;
        break;
      default:
        return false;
    }
    surface_ = GRSurface::Create(width, height, width * 4, 4);
    if (!surface_ || !pages_.Load(kLetters, kPlanet, kName)) return false;
    canvas_ = std::make_unique<Canvas>(surface_->data(), width, height, width * 4);
    canvas_->set_blue_first(blue_first);
    pages_.SetSize(width, height);

    product_ = GetProperty("ro.product.device", GetProperty("ro.lineage.device", ""));
    version_ = GetProperty("ro.lineage.build.version", "");
    for (const char c : GetProperty("ro.lineage.releasetype", "")) release_.push_back(toupper(c));
    for (const char c : GetProperty("ro.boot.slot_suffix", "")) {
      if (c != '_') slot_.push_back(toupper(c));
    }
    return true;
  }

  // Redraws when a computer is connected or not.
  void WatchConnection() {
    std::unique_lock<std::mutex> lock(watch_mutex_);
    while (!watch_changed_.wait_for(lock, std::chrono::seconds(1),
                                    [this] { return watch_stopped_; })) {
      const bool connected = IsComputerConnected();
      std::lock_guard<std::mutex> update(updateMutex);
      if (connected == connected_) continue;
      connected_ = connected;
      if (connected) session_.Connect(Now());
      if (show_text && (drawn_type_ == Page::FASTBOOT || drawn_type_ == Page::LOG)) {
        update_screen_locked();
      }
    }
  }

  // As in the original SelectMenu().
  int FindTarget(const Point& point) const {
    const double x = static_cast<double>(point.x()) / ScreenWidth();
    const double y = static_cast<double>(point.y()) / ScreenHeight();
    double touch_x = x;
    double touch_y = y;
    switch (gr_touch_rotation()) {
      case GRRotation::NONE:
        break;
      case GRRotation::RIGHT:
        touch_x = y;
        touch_y = 1 - x;
        break;
      case GRRotation::DOWN:
        touch_x = 1 - x;
        touch_y = 1 - y;
        break;
      case GRRotation::LEFT:
        touch_x = 1 - y;
        touch_y = x;
        break;
    }
    return pages_.Find(static_cast<int>(touch_x * ScreenWidth()) - gr_overscan_offset_x(),
                       static_cast<int>(touch_y * ScreenHeight()) - gr_overscan_offset_y());
  }

  Orbit MakeOrbit() const {
    if (progressBarType == DETERMINATE) {
      return { Orbit::PROGRESS,
               std::clamp(progressScopeStart + progress * progressScopeSize, 0.f, 1.f) };
    }
    // With text on the screen nothing moves.
    if (!show_text && (current_icon_ == INSTALLING_UPDATE || current_icon_ == ERASING)) {
      constexpr double kSeconds = 4;
      return { Orbit::LOOP, static_cast<float>(fmod(Now(), kSeconds) / kSeconds) };
    }
    return {};
  }

  // Our letters are only enough for English.
  const GRSurface* TranslatedText() const {
    if (locale_.empty() || locale_.starts_with("en")) return nullptr;
    // There is no text for this, and asking for it ends recovery.
    if (current_icon_ == NONE) return nullptr;
    return GetCurrentText();
  }

  Page MakePage() const {
    Page page;
    page.fastboot = fastbootd_logo_enabled_;
    // It is 0 until the battery was read.
    page.battery = is_battery_less || batt_capacity_ == 0 ? -1 : batt_capacity_;
    page.charging = charging_;
    page.device = product_;
    page.slot = slot_;
    page.version = version_;
    page.release = release_;
    page.usb = connected_;
    page.expanded = expanded_;

    if (!show_text) {
      MakeProgress(&page);
      return page;
    }
    if (reading_ && text_ == file_viewer_text_) {
      MakeFile(&page);
      return page;
    }

    const RowMenu* menu = static_cast<const RowMenu*>(menu_.get());
    if (menu_seen_) page.news = session_.News();
    page.news_tone = TextTone(page.news);
    if (menu ? IsSideload(*menu)
             : session_.task() != Session::NONE &&
                   (session_.result() == Session::RUNNING || session_.IsResultNew())) {
      MakeLog(&page);
    } else if (menu && !menu->IsMain()) {
      page.type = Page::MENU;
      DescribeMenu(menu->headers(), &page);
    } else if (page.fastboot) {
      page.type = Page::FASTBOOT;
    } else if (session_.IsResultNew()) {
      MakeLog(&page);
      page.type = Page::HOME;
      if (page.log.size() > 4 && !page.expanded) {
        page.log.erase(page.log.begin(), page.log.end() - 4);
      }
    }
    if (page.type != Page::LOG && page.log.empty()) page.expanded = false;

    if (menu) {
      const bool danger = page.tone == Tone::BAD || page.tone == Tone::WARNING;
      for (const std::string& item : menu->items()) page.rows.push_back(MakeRow(item, danger));
      if (page.type == Page::LOG) page.rows[0].icon = "close";
      if (menu->has_back()) page.rows.push_back({ "Back", "back" });
      page.selected = menu->SelectedRow();
      // Fastbootd cannot go back, and the main menu has nowhere to go.
      page.back = !menu->IsMain() || page.expanded;
    }
    return page;
  }

  // Something runs and there is no text, such as a factory reset which Settings asked for.
  void MakeProgress(Page* page) const {
    if (current_icon_ == NONE && progressBarType == EMPTY) return;
    page->type = Page::PROGRESS;
    page->orbit = MakeOrbit();
    if (TranslatedText() == nullptr) {
      switch (current_icon_) {
        case ERASING:
          page->title = "Erasing\u2026";
          break;
        case INSTALLING_UPDATE:
          page->title = "Installing update";
          break;
        case NO_COMMAND:
          page->title = "No command";
          break;
        case ERROR:
          page->title = "Error";
          page->tone = Tone::BAD;
          break;
        default:
          break;
      }
    }
    if (max_stage > 1 && stage > 0) {
      page->text.push_back(android::base::StringPrintf("Step %d of %d", stage, max_stage));
    }
  }

  void MakeFile(Page* page) const {
    page->type = Page::FILE;
    page->title = file_name_;
    page->back = true;
    for (size_t i = 0; i < text_rows_; i++) page->log.push_back({ "", text_[i], Tone::NORMAL });
    // The last line tells how much was read: --(37% of 1234 bytes)--
    const std::string& last = page->log.back().text;
    const size_t percent = last.find('%');
    if (last.starts_with("--(") && percent != std::string::npos) {
      page->log_state = last.substr(3, percent - 2);
      page->log.pop_back();
    }
  }

  // A task and what it tells.
  void MakeLog(Page* page) const {
    page->type = Page::LOG;
    page->orbit = MakeOrbit();
    const bool update = session_.task() != Session::WIPE;
    switch (session_.task()) {
      case Session::SIDELOAD:
        page->title = "ADB sideload";
        page->log_title = "Sideload log";
        break;
      case Session::RESCUE:
        page->title = "Rescue mode";
        page->log_title = "Rescue log";
        break;
      case Session::WIPE:
        page->title = "Factory reset";
        page->log_title = "Recovery log";
        break;
      default:
        page->title = "Install update";
        page->log_title = "Recovery log";
    }
    std::string status;
    switch (session_.result()) {
      case Session::DONE:
        status = update ? "Update complete" : "Erase complete";
        page->log_state = "Complete";
        page->tone = page->log_tone = Tone::GOOD;
        break;
      case Session::FAILED:
        status = update ? "Update failed" : "Erase failed";
        page->log_state = "Failed";
        page->tone = page->log_tone = Tone::BAD;
        break;
      case Session::CANCELLED:
        status = "Update not installed";
        page->log_state = "Cancelled";
        page->tone = page->log_tone = Tone::WARNING;
        break;
      default:
        if (session_.IsWaiting()) {
          status = session_.task() == Session::SIDELOAD ? "Waiting for a package"
                                                        : "Waiting for the computer";
          page->log_state = "Ready";
          break;
        }
        status = !session_.step().empty() ? session_.step() : update ? "Please wait" : "Erasing";
        if (page->orbit.type == Orbit::PROGRESS) {
          status +=
              android::base::StringPrintf(" \u00b7 %d%%", static_cast<int>(page->orbit.turn * 100));
        }
        page->log_state = "Live";
        page->log_tone = Tone::GOOD;
    }
    if (session_.result() == Session::RUNNING) {
      page->text = { status };
    } else {
      page->title = status;
    }

    for (const Session::Line& line : session_.lines()) {
      const Tone tone = TextTone(line.text);
      page->log.push_back(
          { session_.Time(line), line.text, tone == Tone::BAD ? tone : Tone::NORMAL });
    }
    if (session_.IsWaiting() && page->log.size() == 1) {
      page->log.push_back({ page->log[0].time, "Waiting for USB host", Tone::NORMAL });
    }
    if (session_.IsWaiting() && session_.task() == Session::SIDELOAD) {
      page->command = "adb sideload update.zip";
    }
  }

  // False if this display does not work with our pages.
  std::atomic<bool> ready_ = false;
  Pages pages_;
  std::unique_ptr<GRSurface> surface_;
  std::unique_ptr<Canvas> canvas_;

  // All of this is guarded by updateMutex.
  Session session_;
  bool menu_seen_ = false;
  bool expanded_ = false;
  bool connected_ = false;
  std::string file_name_;
  Orbit drawn_orbit_;
  int drawn_type_ = -1;

  std::atomic<bool> reading_ = false;

  std::string product_;
  std::string slot_;
  std::string version_;
  std::string release_;

  std::thread watch_thread_;
  std::mutex watch_mutex_;
  std::condition_variable watch_changed_;
  bool watch_stopped_ = false;
};

}  // namespace lineage_enhanced

Device* make_device() {
  return new Device(new lineage_enhanced::EnhancedRecoveryUI);
}
