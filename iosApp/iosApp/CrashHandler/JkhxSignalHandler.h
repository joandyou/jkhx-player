#ifndef JKHX_SIGNAL_HANDLER_H
#define JKHX_SIGNAL_HANDLER_H

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Installs an async-signal-safe POSIX signal handler and pre-registers
 * the crash log file path on startup.
 */
void jkhx_install_signal_handler(const char *crash_log_path);

/**
 * Writes an uncaught Objective-C/NSException crash report to the pre-registered path.
 */
void jkhx_write_exception_crash(const char *reason);

#ifdef __cplusplus
}
#endif

#endif /* JKHX_SIGNAL_HANDLER_H */
