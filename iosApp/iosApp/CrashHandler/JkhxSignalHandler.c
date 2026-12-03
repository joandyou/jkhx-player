#include "JkhxSignalHandler.h"

#include <execinfo.h>
#include <fcntl.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <unistd.h>

#define JKHX_CRASH_PATH_MAX 1024
#define JKHX_ALT_STACK_SIZE 65536
#define JKHX_MAX_FRAMES 64

static char g_crash_log_path[JKHX_CRASH_PATH_MAX];
static unsigned char g_alt_stack[JKHX_ALT_STACK_SIZE];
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
        case SIGTRAP: return "SIGTRAP";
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

    stack_t alt_stack;
    alt_stack.ss_sp = g_alt_stack;
    alt_stack.ss_size = sizeof(g_alt_stack);
    alt_stack.ss_flags = 0;
    sigaltstack(&alt_stack, NULL);

    struct sigaction sa;
    for (size_t j = 0; j < sizeof(sa); j++) {
        ((unsigned char *)&sa)[j] = 0;
    }
    sa.sa_handler = jkhx_signal_handler;
    sigemptyset(&sa.sa_mask);
    sa.sa_flags = SA_ONSTACK | SA_RESETHAND;

    sigaction(SIGABRT, &sa, NULL);
    sigaction(SIGSEGV, &sa, NULL);
    sigaction(SIGBUS,  &sa, NULL);
    sigaction(SIGILL,  &sa, NULL);
    sigaction(SIGFPE,  &sa, NULL);
    sigaction(SIGTRAP, &sa, NULL);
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
