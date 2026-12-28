// A Universal launcher keeps the browser build independent of the system Node.
#include <mach-o/dyld.h>
#include <libgen.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

int main(int argc, char *argv[]) {
    char exe[PATH_MAX], absolute[PATH_MAX];
    uint32_t length = sizeof(exe);
    if (_NSGetExecutablePath(exe, &length) || !realpath(exe, absolute)
        || chdir(dirname(absolute)) || chdir("../Resources")) return 1;
    unsetenv("NODE_OPTIONS");
    unsetenv("NODE_PATH");
    const char *script = (argc == 2 && strcmp(argv[1], "--self-test") == 0)
        ? "desktop/scripts/test-mac-compat.mjs"
        : "desktop/scripts/start-mac-compat.mjs";
    execl("../MacOS/node", "node", script, (char *)NULL);
    perror("FILNIO Compat");
    return 1;
}
