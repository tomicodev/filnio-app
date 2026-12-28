package local.filehub.android;

import java.util.Locale;

final class FileTypes {
    private FileTypes() {
    }

    static String extension(String name) {
        String value = name == null ? "" : name;
        int index = value.lastIndexOf('.');
        return index < 0 ? "" : value.substring(index + 1);
    }

    static boolean isImage(String name) {
        String lower = lower(name);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".gif") ||
            lower.endsWith(".webp") || lower.endsWith(".bmp") || lower.endsWith(".tif") || lower.endsWith(".tiff") ||
            lower.endsWith(".ico") || lower.endsWith(".avif") || lower.endsWith(".heic") || lower.endsWith(".heif") ||
            lower.endsWith(".dng") || lower.endsWith(".nef") || lower.endsWith(".cr2") || lower.endsWith(".cr3") ||
            lower.endsWith(".arw") || lower.endsWith(".rw2") || lower.endsWith(".orf") || lower.endsWith(".raf");
    }

    static boolean isRawImage(String name) {
        String lower = lower(name);
        return lower.endsWith(".dng") || lower.endsWith(".nef") || lower.endsWith(".cr2") || lower.endsWith(".cr3") ||
            lower.endsWith(".arw") || lower.endsWith(".rw2") || lower.endsWith(".orf") || lower.endsWith(".raf");
    }

    static boolean isVideo(String name) {
        String lower = lower(name);
        return lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".mov") || lower.endsWith(".qt") ||
            lower.endsWith(".3gp") || lower.endsWith(".3g2") || lower.endsWith(".webm") || lower.endsWith(".mkv") ||
            lower.endsWith(".ts") || lower.endsWith(".mts") || lower.endsWith(".m2ts") || lower.endsWith(".mpeg") ||
            lower.endsWith(".mpg") || lower.endsWith(".m2v") || lower.endsWith(".avi") || lower.endsWith(".wmv") ||
            lower.endsWith(".flv") || lower.endsWith(".ogv") || lower.endsWith(".m3u8") || lower.endsWith(".vob");
    }

    static boolean isR3dVideo(String name) {
        return lower(name).endsWith(".r3d");
    }

    static boolean isAudio(String name) {
        String lower = lower(name);
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".wav") ||
            lower.endsWith(".ogg") || lower.endsWith(".oga") || lower.endsWith(".opus") || lower.endsWith(".flac") ||
            lower.endsWith(".wma") || lower.endsWith(".amr") || lower.endsWith(".aiff") || lower.endsWith(".aif") ||
            lower.endsWith(".mka") || lower.endsWith(".mid") || lower.endsWith(".midi");
    }

    static boolean isPdf(String name) {
        return lower(name).endsWith(".pdf");
    }

    static boolean isArchive(String name) {
        String lower = lower(name);
        return lower.endsWith(".zip") || lower.endsWith(".cbz") || lower.endsWith(".jar") || lower.endsWith(".apk") ||
            lower.endsWith(".7z") || lower.endsWith(".rar") || lower.endsWith(".tar") || lower.endsWith(".tgz") ||
            lower.endsWith(".tar.gz") || lower.endsWith(".gz") || lower.endsWith(".bz2") || lower.endsWith(".xz") ||
            lower.endsWith(".zst");
    }

    static boolean isEpub(String name) {
        return lower(name).endsWith(".epub");
    }

    static boolean isCbz(String name) {
        return lower(name).endsWith(".cbz");
    }

    static boolean isBlend(String name) {
        return lower(name).endsWith(".blend");
    }

    /** FILNIO 3D アプリが端末上でレンダリングできるモデル形式。 */
    static boolean isModel3d(String name) {
        String lower = lower(name);
        return lower.endsWith(".glb") || lower.endsWith(".gltf");
    }

    static boolean isOfficeDocument(String name) {
        String lower = lower(name);
        return lower.endsWith(".docx") || lower.endsWith(".xlsx") || lower.endsWith(".pptx") ||
            lower.endsWith(".odt") || lower.endsWith(".ods") || lower.endsWith(".odp");
    }

    static boolean isHtml(String name) {
        String lower = lower(name);
        return lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xhtml") || lower.endsWith(".svg");
    }

    static boolean isText(String name) {
        String lower = lower(name);
        return lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".markdown") || lower.endsWith(".json") ||
            lower.endsWith(".xml") || lower.endsWith(".csv") || lower.endsWith(".tsv") || lower.endsWith(".log") ||
            lower.endsWith(".ini") || lower.endsWith(".conf") || lower.endsWith(".yml") || lower.endsWith(".yaml") ||
            lower.endsWith(".js") || lower.endsWith(".ts") || lower.endsWith(".tsx") || lower.endsWith(".jsx") ||
            lower.endsWith(".java") || lower.endsWith(".kt") || lower.endsWith(".py") || lower.endsWith(".rb") ||
            lower.endsWith(".go") || lower.endsWith(".rs") || lower.endsWith(".c") || lower.endsWith(".cpp") ||
            lower.endsWith(".h") || lower.endsWith(".hpp") || lower.endsWith(".css") || lower.endsWith(".scss") ||
            lower.endsWith(".sh") || lower.endsWith(".bat") || lower.endsWith(".ps1") || lower.endsWith(".rtf") ||
            lower.endsWith(".sql") || lower.endsWith(".toml") || lower.endsWith(".properties") || lower.endsWith(".gradle");
    }

    static String mimeFor(String name) {
        String lower = lower(name);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".bmp")) return "image/bmp";
        if (lower.endsWith(".tif") || lower.endsWith(".tiff")) return "image/tiff";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".avif")) return "image/avif";
        if (lower.endsWith(".heic")) return "image/heic";
        if (lower.endsWith(".heif")) return "image/heif";
        if (lower.endsWith(".dng")) return "image/x-adobe-dng";
        if (lower.endsWith(".nef")) return "image/x-nikon-nef";
        if (lower.endsWith(".cr2")) return "image/x-canon-cr2";
        if (lower.endsWith(".cr3")) return "image/x-canon-cr3";
        if (lower.endsWith(".arw")) return "image/x-sony-arw";
        if (lower.endsWith(".rw2")) return "image/x-panasonic-rw2";
        if (lower.endsWith(".orf")) return "image/x-olympus-orf";
        if (lower.endsWith(".raf")) return "image/x-fuji-raf";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".m4v")) return "video/mp4";
        if (lower.endsWith(".mov") || lower.endsWith(".qt")) return "video/quicktime";
        if (lower.endsWith(".3gp")) return "video/3gpp";
        if (lower.endsWith(".3g2")) return "video/3gpp2";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mkv")) return "video/x-matroska";
        if (lower.endsWith(".ts") || lower.endsWith(".mts") || lower.endsWith(".m2ts")) return "video/mp2t";
        if (lower.endsWith(".mpeg") || lower.endsWith(".mpg") || lower.endsWith(".m2v")) return "video/mpeg";
        if (lower.endsWith(".avi")) return "video/x-msvideo";
        if (lower.endsWith(".wmv")) return "video/x-ms-wmv";
        if (lower.endsWith(".flv")) return "video/x-flv";
        if (lower.endsWith(".ogv")) return "video/ogg";
        if (lower.endsWith(".m3u8")) return "application/vnd.apple.mpegurl";
        if (lower.endsWith(".vob")) return "video/dvd";
        if (lower.endsWith(".r3d")) return "video/x-red-r3d";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".m4a")) return "audio/mp4";
        if (lower.endsWith(".aac")) return "audio/aac";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".ogg") || lower.endsWith(".oga") || lower.endsWith(".opus")) return "audio/ogg";
        if (lower.endsWith(".flac")) return "audio/flac";
        if (lower.endsWith(".wma")) return "audio/x-ms-wma";
        if (lower.endsWith(".amr")) return "audio/amr";
        if (lower.endsWith(".aiff") || lower.endsWith(".aif")) return "audio/aiff";
        if (lower.endsWith(".mka")) return "audio/x-matroska";
        if (lower.endsWith(".mid") || lower.endsWith(".midi")) return "audio/midi";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (lower.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if (lower.endsWith(".pptx")) return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        if (lower.endsWith(".odt")) return "application/vnd.oasis.opendocument.text";
        if (lower.endsWith(".ods")) return "application/vnd.oasis.opendocument.spreadsheet";
        if (lower.endsWith(".odp")) return "application/vnd.oasis.opendocument.presentation";
        if (lower.endsWith(".epub")) return "application/epub+zip";
        if (lower.endsWith(".blend")) return "application/x-blender";
        if (lower.endsWith(".zip")) return "application/zip";
        if (lower.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (lower.endsWith(".jar")) return "application/java-archive";
        if (lower.endsWith(".cbz")) return "application/vnd.comicbook+zip";
        if (lower.endsWith(".7z")) return "application/x-7z-compressed";
        if (lower.endsWith(".rar")) return "application/vnd.rar";
        if (lower.endsWith(".tar")) return "application/x-tar";
        if (lower.endsWith(".tgz") || lower.endsWith(".tar.gz") || lower.endsWith(".gz")) return "application/gzip";
        if (lower.endsWith(".bz2")) return "application/x-bzip2";
        if (lower.endsWith(".xz")) return "application/x-xz";
        if (lower.endsWith(".zst")) return "application/zstd";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (isText(lower)) return "text/plain";
        return "*/*";
    }

    private static String lower(String name) {
        return (name == null ? "" : name).toLowerCase(Locale.US);
    }
}
