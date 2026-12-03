#include "JkhxSignalHandler.h"

#include <execinfo.h>
#include <fcntl.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <unistd.h>

#define JKHX_CRASH_PATH_MAX 1024
#define JKHX_MAX_FRAMES 64
#define JKHX_NUM_SIGNALS 5

static const int g_handled_signals[JKHX_NUM_SIGNALS] = {
    SIGABRT, SIGSEGV, SIGBUS, SIGILL, SIGFPE
};
static struct sigaction g_prev_actions[JKHX_NUM_SIGNALS];
static char g_crash_log_path[JKHX_CRASH_PATH_MAX];
static volatile sig_atomic_t g_path_ready = 0;

static size_t jkhx_strnlen_safe(const char *s, size_t max_len) {
    size_t len = 0;
    if (!s) return 0;
    while (len < max_len && s[len] != '\0') {
        len++;
    }
    return len;
}

static void jkhx_write_all(int fd, const char *buf, size_t len) {
    size_t offset = 0;
    while (offset < len) {
        ssize_t written = write(fd, buf + offset, len - offset);
        if (written <= 0) break;
        offset += (size_t)written;
    }
}

static void jkhx_write_cstr(int fd, const char *s) {
    if (!s) return;
    jkhx_write_all(fd, s, jkhx_strnlen_safe(s, 4096));
}

static void jkhx_write_int(int fd, int value) {
    char buf[16];
    int idx = 0;
    unsigned int uval;
    if (value < 0) {
        jkhx_write_all(fd, "-", 1);
        uval = (unsigned int)(-(value + 1)) + 1U;
    } else {
        uval = (unsigned int)value;
    }
    if (uval == 0U) {
        jkhx_write_all(fd, "0", 1);
        return;
    }
    while (uval > 0U && idx < (int)sizeof(buf)) {
        buf[idx++] = (char)('0' + (uval % 10U));
        uval /= 10U;
    }
    while (idx > 0) {
        idx--;
        jkhx_write_all(fd, &buf[idx], 1);
    }
}

static const char *jkhx_signal_name(int sig) {
    switch (sig) {
        case SIGABRT: return "SIGABRT";
        case SIGSEGV: return "SIGSEGV";
        case SIGBUS:  return "SIGBUS";
        case SIGILL:  return "SIGILL";
        case SIGFPE:  return "SIGFPE";
        default:      return "UNKNOWN";
    }
}

static void jkhx_signal_handler(int sig) {
    if (g_path_ready && g_crash_log_path[0] != '\0') {
        int fd = open(g_crash_log_path, O_WRONLY | O_CREAT | O_TRUNC, 0644);
        if (fd >= 0) {
            void *frames[JKHX_MAX_FRAMES];
            int count = backtrace(frames, JKHX_MAX_FRAMES);

            jkhx_write_cstr(fd, "=== JKHX Player iOS Fatal POSIX Signal ===\n");
            jkhx_write_cstr(fd, "Signal: ");
            jkhx_write_cstr(fd, jkhx_signal_name(sig));
            jkhx_write_cstr(fd, " (");
            jkhx_write_int(fd, sig);
            jkhx_write_cstr(fd, ")\nBacktrace:\n");
            if (count > 0) {
                backtrace_symbols_fd(frames, count, fd);
            }
            jkhx_write_cstr(fd, "\n");
            fsync(fd);
            close(fd);
        }
    }

    for (int i = 0; i < JKHX_NUM_SIGNALS; i++) {
        if (g_handled_signals[i] == sig) {
            sigaction(sig, &g_prev_actions[i], NULL);
            break;
        }
    }
    raise(sig);
}

void jkhx_install_signal_handler(const char *crash_log_path) {
    size_t i = 0;
    if (!crash_log_path || crash_log_path[0] == '\0') {
        return;
    }

    while (i < (JKHX_CRASH_PATH_MAX - 1) && crash_log_path[i] != '\0') {
        g_crash_log_path[i] = crash_log_path[i];
        i++;
    }
    g_crash_log_path[i] = '\0';
    g_path_ready = 1;

    struct sigaction sa;
    for (size_t j = 0; j < sizeof(sa); j++) {
        ((unsigned char *)&sa)[j] = 0;
    }
    sa.sa_handler = jkhx_signal_handler;
    sigemptyset(&sa.sa_mask);
    sa.sa_flags = SA_RESETHAND;

    for (int k = 0; k < JKHX_NUM_SIGNALS; k++) {
        sigaction(g_handled_signals[k], &sa, &g_prev_actions[k]);
    }
}

void jkhx_write_exception_crash(const char *reason) {
    if (!g_path_ready || g_crash_log_path[0] == '\0') return;
    int fd = open(g_crash_log_path, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) return;

    jkhx_write_cstr(fd, "=== JKHX Player iOS Uncaught NSException ===\n");
    jkhx_write_cstr(fd, reason ? reason : "Unknown exception");
    jkhx_write_cstr(fd, "\n");
    fsync(fd);
    close(fd);
}
