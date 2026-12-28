#import <Foundation/Foundation.h>
#import <NetFS/NetFS.h>
#include <sys/mount.h>
#include <sys/stat.h>
#include <errno.h>
#include <stdio.h>
#include <unistd.h>

static BOOL isEndpoint(NSString *path, NSURL *endpoint) {
    struct statfs fs;
    return statfs(path.fileSystemRepresentation, &fs) == 0 && !strcmp(fs.f_fstypename,"webdav") &&
        !strcmp(fs.f_mntfromname,endpoint.absoluteString.UTF8String);
}

// launchd invokes this at login and periodically to repair a missing mount.
int main(int argc, const char **argv) {
    @autoreleasepool {
        if (argc != 2) return 64;
        NSString *cfg = [NSString stringWithUTF8String:argv[1]];
        NSData *data = [NSData dataWithContentsOfFile:cfg];
        if (!data) return 66;
        NSDictionary *settings = [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
        NSString *root = settings[@"mountRoot"];
        NSURL *url = [NSURL URLWithString:settings[@"davEndpoint"]];
        if (![root isAbsolutePath] || ![url.scheme isEqual:@"http"] || ![url.host isEqual:@"127.0.0.1"] || !url.port) return 65;
        // Preserve an existing direct mount. New mounts use the standard /Volumes location.
        if (isEndpoint(root,url)) return 0;
        struct stat attrs;
        const char *target = root.fileSystemRepresentation;
        BOOL exists = lstat(target,&attrs) == 0;
        if (!exists && errno != ENOENT) return 72;
        NSFileManager *fm = [NSFileManager defaultManager];
        if (exists) {
            if (attrs.st_uid != getuid()) return 73;
            if (S_ISLNK(attrs.st_mode)) {
                NSString *old = [fm destinationOfSymbolicLinkAtPath:root error:nil];
                if (![old.stringByDeletingLastPathComponent isEqual:@"/Volumes"]) return 73;
                if ([fm fileExistsAtPath:root]) return 73;
            } else {
                if (!S_ISDIR(attrs.st_mode)) return 73;
                struct statfs fs;
                if (statfs(target,&fs) || !strcmp(fs.f_mntonname,target)) return 73;
                NSArray *contents = [fm contentsOfDirectoryAtPath:root error:nil];
                if (!contents || contents.count) return 73;
            }
        }
        NSData *auth = [NSData dataWithContentsOfFile:settings[@"credentialFile"]];
        if (!auth) return 77;
        NSDictionary *credentials = [NSJSONSerialization JSONObjectWithData:auth options:0 error:nil];
        NSString *password = credentials[@"davPassword"];
        if (!password.length) return 77;
        NSMutableDictionary *session = [@{(__bridge NSString *)kNAUIOptionKey:(__bridge NSString *)kNAUIOptionNoUI,
            (__bridge NSString *)kNetFSAllowLoopbackKey:@YES, (__bridge NSString *)kNetFSNoUserPreferencesKey:@YES} mutableCopy];
        CFArrayRef points = NULL;
        int result = NetFSMountURLSync((__bridge CFURLRef)url, NULL,
            CFSTR("filnio"),(__bridge CFStringRef)password,(__bridge CFMutableDictionaryRef)session,NULL,&points);
        NSArray *mounted = CFBridgingRelease(points);
        if (result != 0 && result != EEXIST) { fprintf(stderr,"FILNIO mount status %d\n",result); return 1; }
        NSString *volume = nil;
        for (id item in mounted) {
            NSString *candidate = [item isKindOfClass:[NSURL class]] ? [item path] : item;
            if ([candidate isKindOfClass:[NSString class]] && [candidate.stringByDeletingLastPathComponent isEqual:@"/Volumes"] &&
                    isEndpoint(candidate,url)) {volume=candidate;break;}
        }
        if (!volume) return 72;
        if (exists && S_ISDIR(attrs.st_mode) && rmdir(target) != 0) return 73;
        if (exists && S_ISLNK(attrs.st_mode) && unlink(target) != 0) return 73;
        return symlink(volume.fileSystemRepresentation,target) == 0 || isEndpoint(root,url) ? 0 : 1;
    }
}
