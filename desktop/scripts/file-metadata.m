// One directory per call. Never open the contents of a placeholder.
#import <Foundation/Foundation.h>
#import <sys/stat.h>

int main(int argc, const char *argv[]) {
  @autoreleasepool {
    if (argc != 2) return 2;
    NSString *path = [[NSFileManager defaultManager] stringWithFileSystemRepresentation:argv[1] length:strlen(argv[1])];
    NSURL *directory = [NSURL fileURLWithPath:path isDirectory:YES];
    NSArray *children = [[NSFileManager defaultManager] contentsOfDirectoryAtURL:directory
        includingPropertiesForKeys:@[NSURLAddedToDirectoryDateKey] options:0 error:nil];
    if (!children) return 1;
    NSMutableArray *rows = [NSMutableArray arrayWithCapacity:children.count];
    for (NSURL *url in children) {
      @autoreleasepool {
        struct stat st;
        if (lstat(url.fileSystemRepresentation, &st) != 0 || S_ISLNK(st.st_mode)) continue;
        NSDate *added = nil;
        [url getResourceValue:&added forKey:NSURLAddedToDirectoryDateKey error:nil];
        id timestamp = [added isKindOfClass:NSDate.class] && added.timeIntervalSince1970 > 0
            ? @(added.timeIntervalSince1970 * 1000) : NSNull.null;
        [rows addObject:@[url.lastPathComponent, timestamp, @((st.st_flags & SF_DATALESS) != 0)]];
      }
    }
    NSData *json = [NSJSONSerialization dataWithJSONObject:rows options:0 error:nil];
    if (!json) return 1;
    return fwrite(json.bytes, 1, json.length, stdout) == json.length ? 0 : 1;
  }
}
