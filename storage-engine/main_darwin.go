// FILNIO uses Apple's built-in WebDAV filesystem on macOS.
package main

import (
    _ "github.com/rclone/rclone/backend/filnio"
    _ "github.com/rclone/rclone/backend/local"
    _ "github.com/rclone/rclone/backend/sftp"
    "github.com/rclone/rclone/cmd"
    _ "github.com/rclone/rclone/cmd/rc"
    _ "github.com/rclone/rclone/cmd/serve/webdav"
    _ "github.com/rclone/rclone/cmd/version"
)

func main() { cmd.Main() }
