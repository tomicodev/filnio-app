package local.filehub.android;

final class FileItem {
    final String name;
    final String path;
    final boolean directory;
    final long size;
    final long modified;
    String reviewStatus;
    String canonicalPath;
    String markdownRootId;
    String markdownRelativePath;
    String markdownContentHash;
    int markdownOutboundCount;
    int markdownBacklinkCount;
    String markdownLinkSummary;
    String markdownLinkedEntityType;
    String markdownLinkedEntityId;
    String detailOverride;

    FileItem(String name, String path, boolean directory, long size, long modified) {
        this.name = name;
        this.path = path;
        this.directory = directory;
        this.size = size;
        this.modified = modified;
        this.reviewStatus = "";
        this.canonicalPath = "";
        this.markdownRootId = "";
        this.markdownRelativePath = "";
        this.markdownContentHash = "";
        this.markdownOutboundCount = 0;
        this.markdownBacklinkCount = 0;
        this.markdownLinkSummary = "";
        this.markdownLinkedEntityType = "";
        this.markdownLinkedEntityId = "";
        this.detailOverride = "";
    }

    FileItem withReviewStatus(String status, String canonicalPath) {
        this.reviewStatus = status == null ? "" : status;
        this.canonicalPath = canonicalPath == null ? "" : canonicalPath;
        return this;
    }

    FileItem withMarkdownMeta(String rootId, String relativePath, String contentHash) {
        this.markdownRootId = rootId == null ? "" : rootId;
        this.markdownRelativePath = relativePath == null ? "" : relativePath;
        this.markdownContentHash = contentHash == null ? "" : contentHash;
        return this;
    }

    FileItem withMarkdownMeta(String rootId, String relativePath, String contentHash, int outboundCount, int backlinkCount, String linkSummary) {
        withMarkdownMeta(rootId, relativePath, contentHash);
        this.markdownOutboundCount = Math.max(0, outboundCount);
        this.markdownBacklinkCount = Math.max(0, backlinkCount);
        this.markdownLinkSummary = linkSummary == null ? "" : linkSummary;
        return this;
    }

    FileItem withMarkdownEntityLink(String entityType, String entityId) {
        this.markdownLinkedEntityType = entityType == null ? "" : entityType;
        this.markdownLinkedEntityId = entityId == null ? "" : entityId;
        return this;
    }

    FileItem withDetail(String detail) {
        this.detailOverride = detail == null ? "" : detail;
        return this;
    }
}
