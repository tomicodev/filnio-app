package local.filehub.android;

import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Exercises production parsers, file operations and actual Android viewer windows. */
final class FilnioExtendedTests {
    final Instrumentation ins;
    MainActivity activity;
    final File fixtures=new File("/sdcard/Download/FILNIO-QA-full");
    final StringBuilder report=new StringBuilder();
    int failures;
    interface Checked { void run() throws Exception; }
    FilnioExtendedTests(Instrumentation ins){this.ins=ins;}
    void test(String name, Checked action){try{action.run();report.append("PASS "+name+"\n");}catch(Throwable e){failures++;report.append("FAIL "+name+": "+root(e)+"\n");}}
    Throwable root(Throwable e){while(e.getCause()!=null)e=e.getCause();return e;}
    void require(boolean b,String s)throws Exception{if(!b)throw new Exception(s);}
    Object call(String name,Class<?>[] types,Object...args)throws Exception{Method m=MainActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(activity,args);}
    void field(String name,Object value)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(activity,value);}
    Object field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
    void main(Checked action)throws Exception{final Throwable[] error={null};ins.runOnMainSync(()->{try{action.run();}catch(Throwable e){error[0]=e;}});if(error[0]!=null)throw new Exception(error[0]);ins.waitForIdleSync();}
    String text(){StringBuilder b=new StringBuilder();readNode(ins.getUiAutomation().getRootInActiveWindow(),b);return b.toString();}
    void readNode(AccessibilityNodeInfo n,StringBuilder b){if(n==null)return;if(n.getText()!=null)b.append(n.getText()).append('\n');if(n.getContentDescription()!=null)b.append(n.getContentDescription()).append('\n');for(int i=0;i<n.getChildCount();i++)readNode(n.getChild(i),b);n.recycle();}
    void waitText(String value)throws Exception{long until=System.currentTimeMillis()+10000;while(System.currentTimeMillis()<until){if(text().contains(value))return;Thread.sleep(150);}throw new Exception("visible text missing: "+value);}
    File f(String name){return new File(fixtures,name);}
    FileItem item(File f){return new FileItem(f.getName(),f.getPath(),f.isDirectory(),f.length(),f.lastModified());}
    int windowId(){AccessibilityNodeInfo n=ins.getUiAutomation().getRootInActiveWindow();if(n==null)return -1;int id=n.getWindowId();n.recycle();return id;}
    boolean clickClose(AccessibilityNodeInfo node){if(node==null)return false;String text=String.valueOf(node.getText()),desc=String.valueOf(node.getContentDescription());if((text.equals("Close")||text.equals("閉じる")||desc.equals("Close")||desc.equals("閉じる"))&&node.isClickable())return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);for(int i=0;i<node.getChildCount();i++)if(clickClose(node.getChild(i)))return true;return false;}
    boolean hasEditableValue(AccessibilityNodeInfo n,String value){if(n==null)return false;if(n.isEditable()&&value.contentEquals(String.valueOf(n.getText())))return true;for(int i=0;i<n.getChildCount();i++)if(hasEditableValue(n.getChild(i),value))return true;return false;}
    boolean clickText(AccessibilityNodeInfo n,String value){if(n==null)return false;if(n.isClickable()&&value.contentEquals(String.valueOf(n.getText())))return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);for(int i=0;i<n.getChildCount();i++)if(clickText(n.getChild(i),value))return true;return false;}
    void clickAction(String name) throws Exception {
        waitText(name);
        AccessibilityNodeInfo root = ins.getUiAutomation().getRootInActiveWindow();
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(name)) {
            if (!name.contentEquals(String.valueOf(node.getText()))) continue;
            for (AccessibilityNodeInfo row = node; row != null; row = row.getParent()) {
                if (row.isClickable() && row.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
            }
        }
        throw new IOException("Missing action: " + name);
    }

    void runLegacyStorage() {
        test("API 26-29 shared storage grant, copy, rename, collision protection and delete", () -> {
            require(Build.VERSION.SDK_INT >= 26 && Build.VERSION.SDK_INT <= 29, "requires API 26-29");
            Context target = ins.getTargetContext();
            for (String permission : new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE}) {
                require(target.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED,
                        "missing runtime permission " + permission);
            }
            require(Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()), "shared storage unavailable");
            activity = (MainActivity)ins.startActivitySync(new Intent(target, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            // A private app directory would mask missing legacy write access. Never reuse an existing folder.
            File dir = new File(Environment.getExternalStorageDirectory(), ".FILNIO-Legacy-" + UUID.randomUUID());
            require(dir.mkdir(), "cannot create a new test directory in shared storage");
            File source = new File(dir, "原本.txt"), copy = new File(dir, "コピー.txt"), renamed = new File(dir, "変更後.txt");
            try {
                byte[] data = new byte[512 * 1024 + 17];
                new Random(34).nextBytes(data);
                Files.write(source.toPath(), data, StandardOpenOption.CREATE_NEW);
                call("copyRecursive", new Class[]{File.class, File.class}, source, copy);
                require(Arrays.equals(data, Files.readAllBytes(copy.toPath())), "copied bytes differ");
                call("renameLocalFileItem", new Class[]{FileItem.class, String.class}, item(copy), renamed.getName());
                require(!copy.exists() && Arrays.equals(data, Files.readAllBytes(renamed.toPath())), "rename failed");
                boolean refused = false;
                try {
                    call("renameLocalFileItem", new Class[]{FileItem.class, String.class}, item(renamed), source.getName());
                } catch (InvocationTargetException e) {
                    if (!(e.getCause() instanceof Exception)) throw e;
                    refused = true;
                }
                require(refused && renamed.isFile(), "rename did not preserve both files on collision");
                call("deleteRecursive", new Class[]{File.class}, renamed);
                require(!renamed.exists() && Arrays.equals(data, Files.readAllBytes(source.toPath())), "delete changed source");
            } finally {
                // Remove only these fixture names. Never recursively delete unexpected entries.
                for (File file : new File[]{renamed, copy, source}) file.delete();
                require(dir.delete() && !dir.exists(), "shared storage fixture cleanup failed");
            }
        });
        if (activity != null) ins.runOnMainSync(() -> activity.finish());
        Bundle result = new Bundle();
        result.putString("stream", report.toString());
        result.putInt("failures", failures);
        ins.finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    void runReleaseUi() {
        test("system Back from a local folder returns to Home", () -> {
            activity = (MainActivity) ins.startActivitySync(new Intent(ins.getTargetContext(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            File dir = new File(ins.getTargetContext().getExternalFilesDir(null), "back-test");
            File marker = new File(dir, "back-check.txt");
            try {
                require(dir.isDirectory() || dir.mkdirs(), "fixture directory");
                Files.write(marker.toPath(), new byte[0]);
                main(() -> call("goHome", new Class[]{}));
                main(() -> call("openLocal", new Class[]{String.class, String.class}, dir.getPath(), "Back QA"));
                waitText(marker.getName());
                ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                long until = SystemClock.elapsedRealtime() + 3000;
                while (SystemClock.elapsedRealtime() < until && !"filehub://start".equals(field("currentPath"))) {
                    Thread.sleep(80);
                }
                main(() -> require("filehub://start".equals(field("currentPath")) && !activity.isFinishing()
                    && activity.hasWindowFocus(), "system Back left the browser"));
            } finally {
                marker.delete();
                dir.delete();
            }
        });
        test("tools show the offline privacy notice and cancelling the server editor writes nothing", () -> {
            main(() -> call("showToolPlacesActions", new Class[]{}));
            clickAction((String) call("t", new Class[]{String.class}, "Privacy"));
            boolean japanese = (boolean) call("japaneseUi", new Class[]{});
            waitText(japanese ? "FILNIO（TOMICO）" : "FILNIO by TOMICO");
            for (boolean language : new boolean[]{true, false}) {
                String notice = PrivacyNotice.text(language);
                require(notice.contains("FILNIO/servers.txt") && notice.contains("https://tomico.me/"),
                    "missing shared storage or contact details");
            }
            require(clickClose(ins.getUiAutomation().getRootInActiveWindow()), "privacy close");
            ins.waitForIdleSync();
            File file = new File(ins.getTargetContext().getCacheDir(), "filnio-editor-" + UUID.randomUUID() + ".txt");
            try {
                main(() -> call("showServersTextEditor", new Class[]{File.class}, file));
                clickAction((String) call("t", new Class[]{String.class}, "Cancel"));
                ins.waitForIdleSync();
                require(!file.exists(), "opening or cancelling created a server file");
            } finally {
                if (file.isFile()) file.delete();
            }
        });
        for (LicenseNotice notice : LicenseNotice.values()) {
            test("tools open bundled license " + notice.file, () -> {
                String firstLine;
                try (InputStream input = ins.getTargetContext().getAssets().open("licenses/" + notice.file)) {
                    List<String> blocks = LicenseNotice.read(input);
                    require(blocks.size() > 1, "unexpectedly short notice");
                    firstLine = blocks.get(0).trim().split("\n")[0].trim();
                }
                main(() -> call("showToolPlacesActions", new Class[]{}));
                clickAction((String) call("t", new Class[]{String.class}, "Open source licenses"));
                clickAction((String) call("t", new Class[]{String.class}, notice.title));
                waitText(firstLine);
                require(clickClose(ins.getUiAutomation().getRootInActiveWindow()), "license close");
                ins.waitForIdleSync();
            });
        }
        if (activity != null) ins.runOnMainSync(() -> activity.finish());
        Bundle result = new Bundle();
        result.putString("stream", report.toString());
        result.putInt("failures", failures);
        ins.finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    void runSftpIdentity(Bundle args) {
        test("SFTP host identity " + args.getString("phase"), () -> {
            activity = (MainActivity) ins.startActivitySync(new Intent(ins.getTargetContext(), MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            RemoteClient client = (RemoteClient) call("remoteClientFor", new Class[]{String.class}, "sftp");
            int port = Integer.parseInt(args.getString("port"));
            String phase = args.getString("phase");
            java.util.concurrent.FutureTask<Boolean> connection = new java.util.concurrent.FutureTask<>(() -> {
                try {
                    client.connect("127.0.0.1",port,"fixture","fixture","","");
                    return true;
                } catch (Exception ex) { return false; }
                finally { client.close(); }
            });
            new Thread(connection, "filnio-qa-handshake").start();
            if ("approve".equals(phase) || "cancel".equals(phase)) {
                waitText(args.getString("fingerprint"));
                if ("approve".equals(phase)) {
                    require(clickText(ins.getUiAutomation().getRootInActiveWindow(),"一致する・保存して接続"),"approve");
                } else {
                    ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                }
            }
            boolean allowed = "approve".equals(phase) || "reconnect".equals(phase);
            require(connection.get(25, java.util.concurrent.TimeUnit.SECONDS) == allowed,"unexpected handshake result");
        });
        if (activity != null) ins.runOnMainSync(() -> activity.finish());
        Bundle result = new Bundle(); result.putString("stream", report.toString()); result.putInt("failures", failures);
        ins.finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    void runUpgradeProfile(String stage) {
        test("saved remote survives an in-place app update", () -> {
            boolean seed = "seed".equals(stage);
            boolean before = "verify-before".equals(stage);
            require(seed || before || "verify".equals(stage), "unknown upgrade test stage");
            Context context = ins.getTargetContext();
            long version = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
            require(seed || before ? version == 22 : version > 22, "unexpected installed build");
            activity = (MainActivity) ins.startActivitySync(new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            String label = "FILNIO upgrade QA";
            if (seed) {
                Class[] signature = {String.class, String.class, String.class, int.class, String.class, String.class, String.class};
                main(() -> call("upsertConnection", signature, "sftp", label, "upgrade.example.test", 2202, "catalog-qa", "fixture-upgrade", "/archive"));
                SharedPreferences encrypted = (SharedPreferences) call("connectionPrefs", new Class[]{});
                require(encrypted.edit().commit(), "old build could not flush the profile");
            }
            List<String> saved = (List<String>) call("savedConnections", new Class[]{});
            boolean found = false;
            for (String record : saved) {
                String[] parts = (String[]) call("parseConnection", new Class[]{String.class}, record);
                if (!label.equals(parts[0])) continue;
                require("upgrade.example.test".equals(parts[1]) && "2202".equals(parts[2])
                        && "catalog-qa".equals(parts[3]) && "fixture-upgrade".equals(parts[4])
                        && "/archive".equals(parts[5]) && "sftp".equals(parts[6]), "profile fields changed");
                found = true;
            }
            require(found, "missing upgrade fixture");
        });
        if (activity != null) ins.runOnMainSync(() -> activity.finish());
        Bundle result = new Bundle();
        result.putString("stream", report.toString());
        result.putInt("failures", failures);
        ins.finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    void runSecurityInput(){
        test("inbound provider names stay in the app cache folder",()->{
            activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            File folder=new File(ins.getTargetContext().getCacheDir(),"security-input-qa");
            require(folder.isDirectory() || folder.mkdirs(),"fixture folder unavailable");
            try{
                for(String name:new String[]{"../outside.txt","..\\outside.txt","..","/absolute.txt"}){
                    File target=(File)call("safeInboundTarget",new Class[]{File.class,String.class,String.class},folder,name,"fallback");
                    require(target.getCanonicalFile().getParentFile().equals(folder.getCanonicalFile()),"escaped for "+name);
                }
                File normal=(File)call("safeInboundTarget",new Class[]{File.class,String.class,String.class},folder,"日本語.txt","fallback");
                require(normal.getName().equals("日本語.txt"),"normal display name changed");
            }finally{folder.delete();}
        });
        test("incoming files require shared storage or an external read grant", () -> {
            File internal = ins.getTargetContext().getFilesDir();
            require(call("sharedStorageTarget", new Class[]{String.class}, internal.getPath()) == null, "private file accepted");
            File externalPrivate = ins.getTargetContext().getExternalFilesDir(null);
            require(call("sharedStorageTarget", new Class[]{String.class}, externalPrivate.getPath()) == null, "private external file accepted");
            File downloads = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
            require(downloads.getCanonicalFile().equals(call("sharedStorageTarget", new Class[]{String.class}, downloads.getPath())), "public volume missing");
            String own = "content://" + ins.getTargetContext().getPackageName() + ".files/cache/test";
            for (String text : Arrays.asList(own, "file:///test", "content://filnio.qa.ungranted/test")) {
                require(Boolean.FALSE.equals(call("canReadSharedUri", new Class[]{Uri.class}, Uri.parse(text))), "ungranted URI accepted");
            }
        });
        test("authorized loopback playback supports ranges and expires idle registrations", () -> {
            byte[] sample = "FILNIO-media".getBytes(StandardCharsets.UTF_8);
            Map<String, StreamItem> entries = new java.util.concurrent.ConcurrentHashMap<>();
            RemoteStreamServer server = new RemoteStreamServer(entries, new RemoteStreamServer.Delegate() {
                public String mimeFor(String name) { return "application/octet-stream"; }
                public FileItem itemWithSize(FileItem item) { return item; }
                public void copyRange(FileItem item, OutputStream out, long start, long length) throws IOException {
                    out.write(sample, (int)start, (int)length);
                }
                public boolean isExpectedClose(Throwable error) { return error instanceof java.net.SocketException; }
                public void onFailure(FileItem item, Exception error) { throw new AssertionError(error); }
            });
            try {
                FileItem item = new FileItem("sample.bin", "/fixture/sample.bin", false, sample.length, 0L);
                Uri uri = server.register(item);
                require("127.0.0.1".equals(uri.getHost()), "non-loopback stream");
                require(uri.equals(server.register(item)), "active URL changed");
                String token = uri.getPathSegments().get(1);
                require(UUID.fromString(token).version() == 4, "registration lacks random UUID");
                java.net.HttpURLConnection range = (java.net.HttpURLConnection)new java.net.URL(uri.toString()).openConnection();
                try {
                    range.setRequestProperty("Range", "bytes=1-3");
                    require(range.getResponseCode() == 206, "range response");
                    try (java.io.DataInputStream in = new java.io.DataInputStream(range.getInputStream())) {
                        byte[] result = new byte[3]; in.readFully(result);
                        require(Arrays.equals(result, Arrays.copyOfRange(sample, 1, 4)), "range payload");
                    }
                } finally { range.disconnect(); }
                entries.get(token).lastAccessAt = android.os.SystemClock.elapsedRealtime() - java.util.concurrent.TimeUnit.HOURS.toMillis(6);
                java.net.HttpURLConnection expired = (java.net.HttpURLConnection)new java.net.URL(uri.toString()).openConnection();
                try { require(expired.getResponseCode() == 404, "expired registration retained"); }
                finally { expired.disconnect(); }
                require(!uri.equals(server.register(item)), "expired URL reused");
            } finally { server.close(); }
            require(entries.isEmpty(), "registrations retained after shutdown");
        });
        test("external connection change clears saved credentials", () -> {
            String label = "FILNIO-QA-" + UUID.randomUUID();
            Class[] signature = {String.class,String.class,String.class,int.class,String.class,String.class,String.class};
            List<String> original = new ArrayList<>((List<String>) call("savedConnections", new Class[]{}));
            try {
                call("upsertConnection",signature,"sftp",label,"first.example",22,"qa","fixture","/");
                call("upsertConnection",signature,"sftp",label,"first.example",22,"qa","","/");
                List<String> records=(List<String>)call("savedConnections",new Class[]{});
                String[] kept=(String[])call("parseConnection",new Class[]{String.class},records.get(0));
                require("fixture".equals(kept[4]),"same endpoint lost credential");
                call("upsertConnection",signature,"sftp",label,"next.example",22,"qa","","/");
                records=(List<String>)call("savedConnections",new Class[]{});
                String[] changed=(String[])call("parseConnection",new Class[]{String.class},records.get(0));
                require("next.example".equals(changed[1]) && changed[4].isEmpty(),"retarget retained credential");
            } finally { call("saveEncryptedConnections",new Class[]{List.class},original); }
        });
        test("server editor separates credentials from shared text", () -> {
            File file = File.createTempFile("filnio-server-test-", ".txt", ins.getTargetContext().getExternalFilesDir(null));
            List<String> original = new ArrayList<>((List<String>) call("savedConnections", new Class[]{}));
            Class[] signature = {File.class, String.class};
            String input = "# Archive connections\n\nsmb|Archive|archive.example.test|445|qa|fixture-one|/media\n"
                    + "sftp://qa:fixture-two%252F@editing.example.test:2222/work\n"
                    + "qa:fixture-three@compact.example.test qa\n"
                    + "sftp://qa:fixture-ipv6@[2001:db8::8]:2022/\n";
            try {
                require((Integer) call("saveServersEditorText", signature, file, input) == 4, "wrong import count");
                String shared = new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                require(shared.startsWith("# Archive connections\n\n"), "comments or whitespace lost");
                require(!shared.contains("fixture-") && !shared.contains("@"), "shared file includes credentials");
                require(shared.contains("|editing.example.test|2222|qa||/work"), "custom port or path lost");
                require(shared.contains("|[2001:db8::8]|2022|qa||"), "IPv6 endpoint or port lost");
                call("saveServersEditorText", signature, file, shared);
                List<String> saved = (List<String>) call("savedConnections", new Class[]{});
                Map<String,String> passwords = new HashMap<>();
                for (String record : saved) {
                    String[] parts = (String[]) call("parseConnection", new Class[]{String.class}, record);
                    passwords.put(parts[1], parts[4]);
                }
                require("fixture-one".equals(passwords.get("archive.example.test")), "column credential lost");
                require("fixture-two%2F".equals(passwords.get("editing.example.test")), "URI credential lost");
                require("fixture-three".equals(passwords.get("compact.example.test")), "compact credential lost");
                require("fixture-ipv6".equals(passwords.get("[2001:db8::8]")), "IPv6 credential lost");
                String[] legacy = {"Old", "sftp://qa:fixture-old@old.example.test", "22", "qa", "", "/", "sftp", "fixture-key"};
                String exported = (String) call("serverTextLine", new Class[]{String[].class}, (Object) legacy);
                require("sftp|Old|old.example.test|22|qa||/".equals(exported), "legacy export not sanitized");
                try {
                    call("saveServersEditorText", signature, file, input + "invalid-row");
                    throw new AssertionError("invalid input accepted");
                } catch (InvocationTargetException expected) {
                    require(expected.getCause() instanceof IOException, "unexpected rejection");
                }
                require(saved.equals(call("savedConnections", new Class[]{})), "invalid input changed private records");
                require(shared.equals(new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)),
                        "invalid input changed shared file");
            } finally {
                call("saveEncryptedConnections", new Class[]{List.class}, original);
                file.delete();
            }
        });
        if(activity!=null)ins.runOnMainSync(()->activity.finish());
        Bundle result=new Bundle();result.putString("stream",report.toString());result.putInt("failures",failures);
        ins.finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }

    void runConnectionForm(){
        test("new SMB connection defaults to 445 and switches SFTP 22 / SMB 445",()->{
            activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main(()->call("showConnectDialog",new Class[]{String.class,String.class,String.class},"","",""));
            ins.waitForIdleSync();long until=System.currentTimeMillis()+6000;
            while(!hasEditableValue(ins.getUiAutomation().getRootInActiveWindow(),"445")&&System.currentTimeMillis()<until)Thread.sleep(150);
            require(hasEditableValue(ins.getUiAutomation().getRootInActiveWindow(),"445"),"new SMB port is not 445: "+text());
            require(clickText(ins.getUiAutomation().getRootInActiveWindow(),"SFTP"),"SFTP control");ins.waitForIdleSync();
            require(hasEditableValue(ins.getUiAutomation().getRootInActiveWindow(),"22"),"SFTP port is not 22");
            require(clickText(ins.getUiAutomation().getRootInActiveWindow(),"SMB"),"SMB control");ins.waitForIdleSync();
            require(hasEditableValue(ins.getUiAutomation().getRootInActiveWindow(),"445"),"SMB port did not return to 445");
            require(clickClose(ins.getUiAutomation().getRootInActiveWindow()),"close connection form");
        });
        if(activity!=null)ins.runOnMainSync(()->activity.finish());Bundle result=new Bundle();result.putString("stream",report.toString());result.putInt("failures",failures);ins.finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    // A matching row may already exist before filtering, while the previous frame still
    // exposes the nonmatching row through Accessibility. Wait for the entire result.
    void waitFilteredRows(String visible, String hidden) throws Exception {
        long until = SystemClock.elapsedRealtime() + 4000;
        while (SystemClock.elapsedRealtime() < until) {
            String snapshot = text();
            if (snapshot.contains(visible) && !snapshot.contains(hidden)) return;
            Thread.sleep(60);
        }
        throw new Exception("Expected only " + visible + " and no " + hidden);
    }
    void runSearchUx(){
        test("inline search, type filter, clear and folder navigation",()->{
            File dir = new File(ins.getTargetContext().getCacheDir(), "search-ux"); dir.mkdirs();
            File child = new File(dir,"subfolder"); child.mkdirs();
            Files.write(new File(dir,"alpha.txt").toPath(),"alpha".getBytes(StandardCharsets.UTF_8));
            Files.write(new File(dir,"beta.jpg").toPath(),new byte[]{1,2,3});
            activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main(()->call("openLocal",new Class[]{String.class,String.class},dir.getPath(),"Search QA"));
            waitText("alpha.txt");
            main(()->((android.widget.EditText)field("inlineSearch")).setText("alpha"));
            waitFilteredRows("alpha.txt", "beta.jpg");
            main(()->((android.widget.EditText)field("inlineSearch")).setText("not-a-match"));
            require(((android.widget.Button)field("inlineClear")).getVisibility()==android.view.View.VISIBLE,"clear hidden at zero results");
            main(()->((android.widget.Button)field("inlineClear")).performClick());
            waitText("beta.jpg");
            main(()->{field("typeFilter","images");call("render",new Class[]{List.class},field("lastEntries"));});
            waitFilteredRows("beta.jpg", "alpha.txt");
            main(()->call("openLocal",new Class[]{String.class,String.class},child.getPath(),"Subfolder"));
            Thread.sleep(500);ins.waitForIdleSync();
            require("all".equals(field("typeFilter"))&&"".equals(field("filterQuery")),"filters leaked into child");
            main(()->call("goHome",new Class[]{}));
            require("".equals(((android.widget.EditText)field("inlineSearch")).getText().toString()),"home retained query");
        });
        if(activity!=null)ins.runOnMainSync(()->activity.finish());Bundle result=new Bundle();result.putString("stream",report.toString());result.putInt("failures",failures);ins.finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    void assertFullyVisible(String name)throws Exception{
        android.view.View v=(android.view.View)field(name);
        require(v.isShown(),name+" hidden");
        Rect actual=new Rect();require(v.getGlobalVisibleRect(actual),name+" not visible");
        int[] xy=new int[2];v.getLocationOnScreen(xy);
        require(actual.top==xy[1]&&actual.bottom==xy[1]+v.getHeight(),name+" clipped: "+actual+" expected height="+v.getHeight());
        android.view.View root=(android.view.View)field("root");int[] rxy=new int[2];root.getLocationOnScreen(rxy);
        require(actual.bottom<=rxy[1]+root.getHeight()-root.getPaddingBottom(),name+" overlaps system/IME inset");
        require(v.getHeight()>=Math.round(48*activity.getResources().getDisplayMetrics().density),name+" touch height below 48dp");
    }
    void bottomSnapshot(String name)throws Exception{
        Bitmap b=ins.getUiAutomation().takeScreenshot();require(b!=null,"screenshot missing");
        try(FileOutputStream out=new FileOutputStream(new File(ins.getTargetContext().getCacheDir(),name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();
    }
    boolean tapText(AccessibilityNodeInfo node, String label) {
        if (node == null) return false;
        if ((node.getText() != null && node.getText().toString().equalsIgnoreCase(label)) ||
            (node.getContentDescription() != null && node.getContentDescription().toString().equalsIgnoreCase(label))) {
            for (AccessibilityNodeInfo target = node; target != null; target = target.getParent()) {
                if (target.isClickable()) return target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) if (tapText(node.getChild(i), label)) return true;
        return false;
    }

    void tap(String label) throws Exception {
        for (int i = 0; i < 50; i++) {
            if (tapText(ins.getUiAutomation().getRootInActiveWindow(), label)) return;
            Thread.sleep(120);
        }
        throw new Exception("button unavailable: " + label);
    }

    void openWorkspaceTree(File source) throws Exception {
        android.net.Uri dir = android.provider.DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:Documents/" + source.getName());
        main(() -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, dir)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            activity.startActivityForResult(picker, 7201);
        });
        tap("Use this folder");
        tap("Allow");
    }

    void pointer(long down, int action, int x, int y) {
        android.view.MotionEvent e = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        ins.getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    void runWorkspace(int ftpPort, String folder) {
        File source = new File("/sdcard/Documents", folder);
        try {
            activity = (MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main(() -> call("clearFileClipboard", new Class[]{}));
            test("long press and thumbnail tap select two items with four visible actions", () -> {
                main(() -> call("openLocal", new Class[]{String.class,String.class}, source.getPath(), "Workspace"));
                waitText("01-tone.wav");
                main(() -> {
                    field("gridMode", true);
                    call("render", new Class[]{List.class}, field("lastEntries"));
                });
                main(() -> {
                    androidx.recyclerview.widget.RecyclerView list = (androidx.recyclerview.widget.RecyclerView)field("list");
                    Object adapter = list.getAdapter();
                    Field rows = adapter.getClass().getDeclaredField("items");
                    rows.setAccessible(true);
                    List<FileItem> files = (List<FileItem>)rows.get(adapter);
                    FileItem photo = files.stream().filter(f -> f.name.equals("04-image.png")).findFirst().get();
                    FileItem song = files.stream().filter(f -> f.name.equals("01-tone.wav")).findFirst().get();
                    android.view.ViewGroup a = (android.view.ViewGroup)list.findViewHolderForAdapterPosition(files.indexOf(song)).itemView;
                    android.view.ViewGroup b = (android.view.ViewGroup)list.findViewHolderForAdapterPosition(files.indexOf(photo)).itemView;
                    a.performLongClick();
                    b.getChildAt(0).performClick();
                    require(((Set<?>)field("selectedPaths")).size() == 2, "thumbnail opened instead of selecting");
                });
                main(() -> {
                    assertFullyVisible("selectionActions");
                    require(((android.view.ViewGroup)field("selectionActions")).getChildCount() == 4, "expected four actions");
                });
                bottomSnapshot("workspace-selection");
                main(() -> call("clearSelection", new Class[]{}));
            });
            test("play, navigate, append and remove from live Media3 queue", () -> {
                openWorkspaceTree(source);
                waitText("01-tone.wav");
                main(() -> {
                    List<FileItem> entries = (List<FileItem>)field("lastEntries");
                    FileItem track = entries.stream().filter(f -> f.name.equals("01-tone.wav") && f.path.startsWith("content://")).findFirst().get();
                    call("openFile", new Class[]{FileItem.class}, track);
                });
                Thread.sleep(1000);
                main(() -> call("detachAudioPlayerDialog", new Class[]{}));
                File other = new File(source,"Other");
                main(() -> call("openLocal", new Class[]{String.class,String.class}, other.getPath(), "Other"));
                waitText("03-tone.wav");
                main(() -> {
                    androidx.media3.exoplayer.ExoPlayer player = (androidx.media3.exoplayer.ExoPlayer)field("activeAudioPlayer");
                    require(player.isPlaying() && player.getMediaItemCount() == 2, "playback or queue changed on navigation");
                    call("enqueueAudio", new Class[]{FileItem.class,boolean.class}, item(new File(other,"03-tone.wav")), true);
                    require(player.getMediaItemCount() == 3 && player.getMediaItemAt(1).mediaId.endsWith("03-tone.wav"), "play next");
                });
                bottomSnapshot("workspace-queue");
                AccessibilityNodeInfo window = ins.getUiAutomation().getRootInActiveWindow();
                Rect from = new Rect(), to = new Rect();
                window.findAccessibilityNodeInfosByText("Reorder 03-tone.wav").get(0).getBoundsInScreen(from);
                window.findAccessibilityNodeInfosByText("Reorder 02-tone.wav").get(0).getBoundsInScreen(to);
                long down = SystemClock.uptimeMillis();
                pointer(down, android.view.MotionEvent.ACTION_DOWN, from.centerX(), from.centerY());
                Thread.sleep(130);
                for (int n = 1; n <= 10; n++) {
                    pointer(down, android.view.MotionEvent.ACTION_MOVE, from.centerX(),
                        from.centerY() + (to.bottom - 3 - from.centerY()) * n / 10);
                    Thread.sleep(25);
                }
                pointer(down, android.view.MotionEvent.ACTION_UP, from.centerX(), to.bottom - 3);
                main(() -> {
                    androidx.media3.exoplayer.ExoPlayer player = (androidx.media3.exoplayer.ExoPlayer)field("activeAudioPlayer");
                    require(player.getMediaItemAt(2).mediaId.endsWith("03-tone.wav"), "drag " + from + " → " + to + " ended with " + player.getMediaItemAt(2).mediaId);
                });
                tap("Remove from queue 03-tone.wav");
                main(() -> {
                    androidx.media3.exoplayer.ExoPlayer player = (androidx.media3.exoplayer.ExoPlayer)field("activeAudioPlayer");
                    require(player.getMediaItemCount() == 2 && player.isPlaying(), "queue edit interrupted playback");
                    require(new File(other,"03-tone.wav").exists(), "queue removal deleted file");
                });
                ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                main(() -> call("stopActiveAudio", new Class[]{}));
            });
            test("system document tree to FTP tray and byte-for-byte read-back", () -> {
                openWorkspaceTree(source);
                String destination = "/workspace-" + System.nanoTime();
                RemoteClient setup = new FtpClient(false, null);
                try {
                    setup.connect("10.0.2.2", ftpPort, "anonymous", "demo@example.invalid", "", "");
                    setup.mkdir(destination);
                    setup.upload(new File(source,"tray-demo.txt").getPath(), destination + "/destination-marker.txt");
                } finally { setup.close(); }
                waitText("tray-demo.txt");
                main(() -> {
                    List<FileItem> entries = (List<FileItem>)field("lastEntries");
                    FileItem document = entries.stream().filter(f -> f.name.equals("tray-demo.txt") && f.path.startsWith("content://")).findFirst().get();
                    call("copyItem", new Class[]{FileItem.class,boolean.class}, document, false);
                    call("connectRemote", new Class[]{String.class,String.class,String.class,int.class,String.class,String.class,String.class,String.class},
                        "ftp", "Demo NAS", "10.0.2.2", ftpPort, "anonymous", "demo@example.invalid", "", destination);
                });
                waitText("destination-marker.txt");
                bottomSnapshot("workspace-tray");
                main(() -> {
                    require(((android.widget.TextView)field("traySummary")).isShown(), "tray hidden");
                    assertFullyVisible("clipboardPasteButton");
                    ((android.widget.Button)field("clipboardPasteButton")).performClick();
                });
                waitText("tray-demo.txt");
                byte[] expected = Files.readAllBytes(new File(source,"tray-demo.txt").toPath());
                File check = new File(activity.getCacheDir(),"transfer-readback.txt");
                RemoteClient verify = new FtpClient(false, null);
                try {
                    verify.connect("10.0.2.2", ftpPort, "anonymous","demo@example.invalid","","");
                    long until = System.currentTimeMillis()+10000;
                    while (verify.list(destination).stream().noneMatch(f -> f.name.equals("tray-demo.txt")) && System.currentTimeMillis()<until) Thread.sleep(100);
                    verify.download(destination + "/tray-demo.txt",check.getPath());
                    require(Arrays.equals(expected, Files.readAllBytes(check.toPath())), "copied bytes differ");
                } finally { verify.close(); }
            });
        } catch (Throwable e) { failures++; report.append("FAIL setup: " + root(e) + "\n"); }
        finally { if (activity != null) ins.runOnMainSync(() -> activity.finish()); }
        Bundle result = new Bundle();
        result.putString("stream", report.toString());
        result.putInt("failures", failures);
        ins.finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    void captureFileBrowser(String path) {
        Locale original = Locale.getDefault();
        try {
            activity = (MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main(() -> {
                Locale.setDefault(Locale.JAPANESE);
                call("buildUi", new Class[]{});
                call("openLocal", new Class[]{String.class,String.class}, path, new File(path).getName());
            });
            waitText("旅の記録_海.png");
            main(() -> {
                field("gridMode", true);
                call("render", new Class[]{List.class}, field("lastEntries"));
            });
            Thread.sleep(1200);
            bottomSnapshot("review-browse");
            main(() -> {
                for (FileItem file : (List<FileItem>)field("lastEntries")) {
                    if (file.name.startsWith("旅の記録_")) call("toggleSelection", new Class[]{FileItem.class}, file);
                }
            });
            Thread.sleep(500);
            bottomSnapshot("review-selection");
            main(() -> call("copySelection", new Class[]{boolean.class}, false));
            File delivery = new File(path, "納品用");
            main(() -> call("openLocal", new Class[]{String.class,String.class}, delivery.getPath(), delivery.getName()));
            Thread.sleep(900);
            bottomSnapshot("review-tray");
            File music = new File(new File(path).getParentFile(), "Music");
            if (music.isDirectory() && new File(music, "朝のテーマ.wav").exists()) {
                main(() -> {
                    call("clearFileClipboard", new Class[]{});
                    call("openLocal", new Class[]{String.class,String.class}, music.getPath(), "音楽");
                });
                waitText("朝のテーマ.wav");
                main(() -> call("openFile", new Class[]{FileItem.class}, item(new File(music, "朝のテーマ.wav"))));
                Thread.sleep(1000);
                main(() -> call("detachAudioPlayerDialog", new Class[]{}));
                main(() -> call("openLocal", new Class[]{String.class,String.class}, path, "Travel"));
                waitText("旅の記録_海.png");
                main(() -> call("showAudioQueueEditor", new Class[]{}));
                Thread.sleep(700);
                bottomSnapshot("review-queue");
            }
        } catch (Throwable error) { report.append(root(error)); failures++; }
        finally { Locale.setDefault(original); if (activity != null) ins.runOnMainSync(() -> activity.finish()); }
        Bundle result = new Bundle();
        result.putString("stream", failures == 0 ? "PASS review screenshots" : report.toString());
        ins.finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    void runBottomBar(){
        Locale original=Locale.getDefault();Locale.setDefault(Locale.JAPANESE);
        try{
            activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main(()->{Locale.setDefault(Locale.JAPANESE);call("buildUi",new Class[]{});});
            File dir=new File(ins.getTargetContext().getCacheDir(),"bottom-qa");dir.mkdirs();File file=new File(dir,"sample.txt");Files.write(file.toPath(),new byte[]{1});
            main(()->call("openLocal",new Class[]{String.class,String.class},dir.getPath(),"QA"));waitText("sample.txt");
            test("normal bar inside system insets",()->{Thread.sleep(200);main(()->{assertFullyVisible("bottomViewChip");assertFullyVisible("bottomSortChip");});});
            test("local clipboard three buttons fully visible",()->{
                main(()->call("copyItem",new Class[]{FileItem.class,boolean.class},item(file),false));Thread.sleep(200);
                main(()->{assertFullyVisible("clipboardPasteButton");assertFullyVisible("clipboardChooseButton");assertFullyVisible("clipboardClearButton");});bottomSnapshot("bottom-local");
            });
            test("virtual media clipboard two buttons fully visible",()->{
                main(()->{field("currentPath","media://images");call("render",new Class[]{List.class},field("lastEntries"));});Thread.sleep(200);
                main(()->{assertFullyVisible("clipboardChooseButton");assertFullyVisible("clipboardClearButton");require(((android.view.View)field("clipboardPasteButton")).getVisibility()==android.view.View.GONE,"virtual paste should be hidden");});bottomSnapshot("bottom-media");
            });
            test("selection actions fully visible",()->{
                main(()->{field("currentPath",dir.getPath());((Set<String>)field("selectedPaths")).add(file.getPath());call("render",new Class[]{List.class},field("lastEntries"));});Thread.sleep(200);
                main(()->assertFullyVisible("selectionActions"));bottomSnapshot("bottom-selection");
            });
            test("landscape clipboard fully visible",()->{
                main(()->{((Set<String>)field("selectedPaths")).clear();call("render",new Class[]{List.class},field("lastEntries"));activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);});
                long until=System.currentTimeMillis()+5000;while(activity.getResources().getConfiguration().orientation!=android.content.res.Configuration.ORIENTATION_LANDSCAPE&&System.currentTimeMillis()<until)Thread.sleep(100);Thread.sleep(300);
                main(()->{assertFullyVisible("clipboardPasteButton");assertFullyVisible("clipboardChooseButton");assertFullyVisible("clipboardClearButton");});bottomSnapshot("bottom-landscape");
            });
        }catch(Throwable e){failures++;report.append("FAIL setup: "+root(e)+"\n");}
        finally{Locale.setDefault(original);if(activity!=null)ins.runOnMainSync(()->{activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);activity.finish();});}
        Bundle result=new Bundle();result.putString("stream",report.toString());result.putInt("failures",failures);ins.finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    void viewer(String name,String expected)throws Exception{
        final int before=windowId();
        File file=f(name);main(()->call("openLocalFile",new Class[]{FileItem.class},item(file)));
        boolean opened=false;long until=System.currentTimeMillis()+10000;
        while(System.currentTimeMillis()<until){if(windowId()!=before&&windowId()!=-1){opened=true;break;}Thread.sleep(100);}
        require(opened,"viewer window did not open: "+name);
        try{waitText(expected);}finally{require(clickClose(ins.getUiAutomation().getRootInActiveWindow()),"viewer close control missing: "+name);ins.waitForIdleSync();until=System.currentTimeMillis()+3000;while(windowId()!=before&&System.currentTimeMillis()<until)Thread.sleep(100);require(!activity.isFinishing(),"viewer close finished browser activity");}
    }
    void runDriveRenewal(){
        Locale originalLocale=Locale.getDefault();
        Locale.setDefault(Locale.JAPAN);
        SharedPreferences prefs = ins.getTargetContext().getSharedPreferences("filehub", Context.MODE_PRIVATE);
        Map<String, ?> before = new HashMap<>(prefs.getAll());
        try {
            activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            prefs = (SharedPreferences) call("prefs", new Class[]{});
            before = new HashMap<>(prefs.getAll());
            final SharedPreferences savedPrefs = prefs;
            Uri folder=Uri.parse("content://com.google.android.apps.docs.storage/tree/renew-fixture/document/renew-fixture");
            String label="Drive renewal QA";
            test("Drive permission recovery is an action, with no fake files or internal URI",()->{
                main(()->{
                    Locale.setDefault(Locale.JAPAN);
                    call("saveDocumentRoot",new Class[]{String.class,String.class},label,folder.toString());
                    field("gridMode",true);
                    call("showDocumentPermissionExpired",new Class[]{Uri.class,String.class},folder,label);
                });
                waitText("権限を更新");
                String visible=text();
                require(!visible.contains("drive-expired")&&!visible.contains("Google Driveフォルダを追加")&&!visible.contains("Google Driveフォルダを削除"),"old recovery UI remains");
                require(folder.toString().equals(field("currentPath")),"recovery lost the original folder");
                List<FileItem> rows=(List<FileItem>)field("lastEntries");
                require(rows.size()==2,"recovery includes unrelated entries");
                for(FileItem row:rows)require((Boolean)call("isStateRow",new Class[]{FileItem.class},row)&&!row.directory,"recovery action looks like a file/folder");
                Bitmap screenshot=ins.getUiAutomation().takeScreenshot();
                try(OutputStream out=new FileOutputStream(new File(ins.getTargetContext().getExternalFilesDir(null),"drive-renewal.png"))){require(screenshot!=null,"screenshot missing");screenshot.compress(Bitmap.CompressFormat.PNG,100,out);}
                finally{if(screenshot!=null)screenshot.recycle();}
            });
            test("renewal picker targets the saved folder and requests persistent access",()->{
                Intent picker=(Intent)call("documentPermissionRenewalIntent",new Class[]{Uri.class},folder);
                require(Intent.ACTION_OPEN_DOCUMENT_TREE.equals(picker.getAction()),"wrong picker");
                require(folder.equals(picker.getParcelableExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI)),"picker did not open the existing folder");
                require((picker.getFlags()&Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)!=0,"grant would not survive restart");
            });
            test("cancelled renewal preserves saved registrations and can be retried",()->{
                String roots=savedPrefs.getString("document_roots","");
                main(()->{
                    field("pendingDocumentPermissionFolder",folder);field("pendingDocumentPermissionLabel",label);
                    call("finishDocumentPermissionRenewal",new Class[]{int.class,Intent.class},Activity.RESULT_CANCELED,null);
                });
                require(roots.equals(savedPrefs.getString("document_roots","")),"cancel changed saved folders");
                require(field("pendingDocumentPermissionFolder")==null,"cancel left a pending request");
                waitText("権限を更新");
            });
            test("different folder or provider cannot replace the original registration",()->{
                String roots=savedPrefs.getString("document_roots","");
                Uri other=Uri.parse("content://com.google.android.apps.docs.storage/tree/other-folder");
                Uri otherProvider=Uri.parse("content://other.provider/tree/renew-fixture");
                require(!(Boolean)call("isDocumentPermissionRenewalTarget",new Class[]{Uri.class,Uri.class},folder,otherProvider),"cross-provider identity collision");
                require((Boolean)call("isDocumentPermissionRenewalTarget",new Class[]{Uri.class,Uri.class},folder,Uri.parse("content://com.google.android.apps.docs.storage/tree/renew-fixture")),"same tree rejected");
                main(()->{
                    field("pendingDocumentPermissionFolder",folder);field("pendingDocumentPermissionLabel",label);
                    call("finishDocumentPermissionRenewal",new Class[]{int.class,Intent.class},Activity.RESULT_OK,new Intent().setData(other).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                });
                require(roots.equals(savedPrefs.getString("document_roots","")),"wrong folder changed saved roots");
                require(folder.toString().equals(field("currentPath")),"wrong folder was opened");
            });
            test("failed persistence leaves recovery available without adding a folder",()->{
                String roots=savedPrefs.getString("document_roots","");
                main(()->{
                    field("pendingDocumentPermissionFolder",folder);field("pendingDocumentPermissionLabel",label);
                    call("finishDocumentPermissionRenewal",new Class[]{int.class,Intent.class},Activity.RESULT_OK,new Intent().setData(Uri.parse("content://com.google.android.apps.docs.storage/tree/renew-fixture")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                });
                require(roots.equals(savedPrefs.getString("document_roots","")),"failed grant changed saved roots");
                waitText("権限を更新");
            });
            test("pending renewal target survives activity recreation",()->{
                Bundle state=new Bundle();
                main(()->{
                    field("pendingDocumentPermissionFolder",folder);field("pendingDocumentPermissionLabel",label);
                    call("onSaveInstanceState",new Class[]{Bundle.class},state);
                });
                require(folder.toString().equals(state.getString("renewDocumentFolder"))&&label.equals(state.getString("renewDocumentLabel")),"picker result would lose its target");
            });
            test("system picker renews persistent access and reopens the existing folder",()->{
                File dir=new File("/sdcard/Documents/FILNIO-Renewal-QA");
                require(dir.mkdirs()||dir.isDirectory(),"fixture folder unavailable");
                File marker=new File(dir,"permission-restored.txt");
                Files.write(marker.toPath(),"renewal fixture".getBytes(StandardCharsets.UTF_8));
                Uri local=Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FFILNIO-Renewal-QA/document/primary%3ADocuments%2FFILNIO-Renewal-QA");
                Uri localTree=Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FFILNIO-Renewal-QA");
                try {
                    main(()->{
                        call("saveDocumentRoot",new Class[]{String.class,String.class},"Local renewal QA",local.toString());
                        call("showDocumentPermissionExpired",new Class[]{Uri.class,String.class},local,"Local renewal QA");
                    });
                    String roots=savedPrefs.getString("document_roots","");
                    require(!(Boolean)call("hasPersistedDocumentReadPermission",new Class[]{Uri.class},local),"fixture already has a grant");
                    main(()->call("openPath",new Class[]{String.class,String.class},"action://drive-renew",""));
                    clickPickerButton("Use this folder","USE THIS FOLDER","このフォルダを使用");
                    clickPickerButton("Allow","ALLOW","許可");
                    // DocumentsUI also shows the marker before the asynchronous folder read finishes.
                    long until = SystemClock.elapsedRealtime() + 10000;
                    boolean[] listed = {false};
                    boolean visible = false;
                    while (SystemClock.elapsedRealtime() < until) {
                        main(() -> listed[0] = local.toString().equals(field("currentPath"))
                                && ((List<FileItem>)field("lastEntries")).stream().anyMatch(f -> marker.getName().equals(f.name)));
                        if (listed[0]) {
                            AccessibilityNodeInfo root = ins.getUiAutomation().getRootInActiveWindow();
                            if (root != null) {
                                boolean inApp = activity.getPackageName().equals(String.valueOf(root.getPackageName()));
                                StringBuilder frame = new StringBuilder();
                                readNode(root, frame);
                                visible = inApp && frame.indexOf(marker.getName()) >= 0;
                                if (visible) break;
                            }
                        }
                        Thread.sleep(100);
                    }
                    require((Boolean)call("hasPersistedDocumentReadPermission",new Class[]{Uri.class},local),"read permission was not persisted");
                    require(local.toString().equals(field("currentPath")),"did not return to the original folder");
                    require(roots.equals(savedPrefs.getString("document_roots","")),"successful renewal duplicated or renamed a saved folder");
                    require(listed[0],"folder listing not loaded");
                    require(visible,"renewed file missing from FILNIO window");
                } finally {
                    try{ins.getTargetContext().getContentResolver().releasePersistableUriPermission(localTree,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}catch(Exception ignored){}
                    marker.delete();dir.delete();
                }
            });
        } catch(Throwable e){failures++;report.append("FAIL setup: "+root(e)+"\n");}
        finally {
            Locale.setDefault(originalLocale);
            SharedPreferences.Editor edit=prefs.edit().clear();
            for(Map.Entry<String,?> entry:before.entrySet()){
                Object value=entry.getValue();String key=entry.getKey();
                if(value instanceof String)edit.putString(key,(String)value);
                else if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);
                else if(value instanceof Integer)edit.putInt(key,(Integer)value);
                else if(value instanceof Long)edit.putLong(key,(Long)value);
                else if(value instanceof Float)edit.putFloat(key,(Float)value);
                else if(value instanceof Set)edit.putStringSet(key,(Set<String>)value);
            }
            edit.commit();
            if(activity!=null)ins.runOnMainSync(()->activity.finish());
        }
        Bundle result=new Bundle();result.putString("stream",report.toString());result.putInt("failures",failures);ins.finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    void clickPickerButton(String... labels)throws Exception{
        long until=System.currentTimeMillis()+15000;
        while(System.currentTimeMillis()<until){
            for(String label:labels)if(clickText(ins.getUiAutomation().getRootInActiveWindow(),label)){ins.waitForIdleSync();return;}
            Thread.sleep(150);
        }
        throw new Exception("picker button missing: "+Arrays.toString(labels)+"; visible: "+text());
    }
    void runDrive(){
        RemoteClient client=new SftpClient((h, port, fp) -> {
            File fixture = new File(ins.getTargetContext().getFilesDir(), "qa.json");
            return fp.equals(new org.json.JSONObject(new String(Files.readAllBytes(fixture.toPath()),StandardCharsets.UTF_8)).getString("sftpFingerprint"));
        });
        test("real provider save dialog export",()->{
            org.json.JSONObject c=new org.json.JSONObject(new String(Files.readAllBytes(new File(ins.getTargetContext().getFilesDir(),"qa.json").toPath()),StandardCharsets.UTF_8));
            client.connect(c.getString("host"),c.getInt("sftp"),c.getString("username"),c.getString("password"),"","");
            activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            String name="FILNIO-QA-drive-export-20261022.txt";
            File source=new File(ins.getTargetContext().getCacheDir(),name);Files.write(source.toPath(),"FILNIO Drive export 日本語 😀\n".getBytes(StandardCharsets.UTF_8));
            client.upload(source.getPath(),"/"+name);
            main(()->{field("sftp",client);call("showRemoteSaveAsDialog",new Class[]{FileItem.class},new FileItem(name,"/"+name,false,source.length(),source.lastModified()));});
            boolean[] saved={false};long until=System.currentTimeMillis()+240000;
            while(System.currentTimeMillis()<until&&!saved[0]){main(()->{for(String line:(List<String>)field("transferLog"))if(line.contains("Downloaded with save dialog: "+name))saved[0]=true;});Thread.sleep(250);}
            client.delete("/"+name,false);source.delete();require(saved[0],"provider save did not finish");
        });
        client.close();if(activity!=null)ins.runOnMainSync(()->activity.finish());Bundle result=new Bundle();result.putString("stream",report.toString());result.putInt("failures",failures);ins.finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    void run(){
        try{
            activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            ins.waitForIdleSync();
            require(fixtures.isDirectory(),"fixtures missing");
            for(String ext:new String[]{"docx","xlsx","pptx","odt","ods","odp"})test("Office text "+ext,()->{
                String value=(String)call("readOfficePreview",new Class[]{String.class,File.class},"sample."+ext,f("sample."+ext));
                require(value.contains("FILNIO "+ext.toUpperCase()+" 日本語"),"content mismatch");
                viewer("sample."+ext,"FILNIO "+ext.toUpperCase()+" 日本語");
            });
            test("Office UTF-8 across read boundary",()->{String v=(String)call("readOfficePreview",new Class[]{String.class,File.class},"utf8-boundary.docx",f("utf8-boundary.docx"));require(v.contains("日本語😀境界")&&!v.contains("�"),"UTF-8 corruption");});
            test("EPUB spine order and UI",()->{
                List<?> chapters=(List<?>)call("readEpubChapters",new Class[]{File.class},f("sample.epub"));require(chapters.size()==2,"chapter count");
                Field html=chapters.get(0).getClass().getDeclaredField("html");html.setAccessible(true);
                require(html.get(chapters.get(0)).toString().contains("FIRST"),"spine order");
                viewer("sample.epub","FIRST");
            });
            test("PDF two pages render distinct content",()->{
                try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(f("sample.pdf"),ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){
                    require(renderer.getPageCount()==2,"page count");int[][] pixels=new int[2][400*300];
                    for(int i=0;i<2;i++){try(PdfRenderer.Page p=renderer.openPage(i)){Bitmap b=Bitmap.createBitmap(400,300,Bitmap.Config.ARGB_8888);b.eraseColor(Color.WHITE);p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);b.getPixels(pixels[i],0,400,0,0,400,300);b.recycle();}}
                    require(!Arrays.equals(pixels[0],pixels[1]),"pages render identically");require(Arrays.stream(pixels[0]).distinct().count()>2,"blank render");
                }
                viewer("sample.pdf","sample.pdf");
            });
            test("HTML actual viewer",()->viewer("sample.html","FILNIO HTML QA"));
            test("Empty text actual viewer",()->viewer("empty.txt","empty.txt"));
            for(String ext:new String[]{"zip","cbz","jar"})test("archive list "+ext,()->{String s=(String)call("readArchivePreview",new Class[]{File.class},f("sample."+ext));require(s.contains("Entries:"),"missing entries");viewer("sample."+ext,"Entries:");});
            test("unsupported archive explicit fallback",()->viewer("unsupported.7z","Entry listing is available"));
            test("R3D absent proxy explicit fallback",()->viewer("missing-preview.R3D","R3D"));
            test("unknown binary actual viewer",()->viewer("unknown.bin","unknown.bin"));
            test("search, type filters, hidden files and sort",()->{
                List<FileItem> values=new ArrayList<>(Arrays.asList(new FileItem("z.txt","/z.txt",false,3,30),new FileItem("a.png","/a.png",false,1,10),new FileItem(".hidden","/.hidden",false,2,20)));
                field("browseHome",false);field("showHidden",false);field("sortMode","name");field("sortAscending",true);field("typeFilter","all");field("filterQuery","");
                List<FileItem> out=(List<FileItem>)call("filtered",new Class[]{List.class},values);require(out.size()==2&&out.get(0).name.equals("a.png"),"name/hidden");
                field("typeFilter","images");out=(List<FileItem>)call("filtered",new Class[]{List.class},values);require(out.size()==1&&out.get(0).name.equals("a.png"),"image filter");
                field("typeFilter","all");field("filterQuery","Z.TXT");out=(List<FileItem>)call("filtered",new Class[]{List.class},values);require(out.size()==1&&out.get(0).name.equals("z.txt"),"case insensitive search");
                field("filterQuery","");field("showHidden",true);field("sortMode","size");field("sortAscending",false);out=(List<FileItem>)call("filtered",new Class[]{List.class},values);require(out.size()==3&&out.get(0).size==3,"size descending");
                field("showHidden",false);field("sortMode","name");field("sortAscending",true);
            });
            File work=new File(ins.getTargetContext().getCacheDir(),"extended-qa");work.mkdirs();
            test("recursive local copy, rename, overwrite/path rejection and delete",()->{
                File from=new File(work,"source");from.mkdirs();File nested=new File(from,"日本語.txt");Files.write(nested.toPath(),"payload 日本語".getBytes(StandardCharsets.UTF_8));
                File copy=new File(work,"copy");call("copyRecursive",new Class[]{File.class,File.class},from,copy);require(Arrays.equals(Files.readAllBytes(nested.toPath()),Files.readAllBytes(new File(copy,"日本語.txt").toPath())),"copy bytes");
                File target=new File(copy,"日本語.txt");call("renameLocalFileItem",new Class[]{FileItem.class,String.class},item(target),"renamed.txt");require(new File(copy,"renamed.txt").isFile(),"rename");
                Files.write(target.toPath(),new byte[]{7});boolean refused=false;try{call("renameLocalFileItem",new Class[]{FileItem.class,String.class},item(target),"renamed.txt");}catch(Exception e){refused=true;}require(refused,"overwriting rename");
                refused=false;try{call("renameLocalFileItem",new Class[]{FileItem.class,String.class},item(target),"../escape");}catch(Exception e){refused=true;}require(refused,"path escape");
                call("deleteRecursive",new Class[]{File.class},copy);require(!copy.exists(),"delete");
            });
            test("ZIP round trip and traversal rejection",()->{
                File zip=new File(work,"roundtrip.zip");try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(zip))){call("addToZip",new Class[]{File.class,String.class,ZipOutputStream.class},new File(work,"source"),"source",out);}
                File dest=new File(work,"unzip");call("unzipFile",new Class[]{File.class,File.class},zip,dest);require(new File(dest,"source/日本語.txt").isFile(),"roundtrip");
                boolean refused=false;try{call("unzipFile",new Class[]{File.class,File.class},f("unsafe.zip"),new File(work,"unsafe"));}catch(Exception e){refused=true;}require(refused&&!new File(work,"escaped.txt").exists(),"ZIP traversal");
            });
            test("trash restore metadata round trip",()->{File tr=new File(work,"trash-item");Files.write(tr.toPath(),new byte[]{1});call("writeTrashMeta",new Class[]{File.class,String.class},tr,"/original/日本語.txt");require("/original/日本語.txt".equals(call("readTrashOriginalPath",new Class[]{File.class},tr)),"trash original path");});
            test("actual trash move and restore preserves bytes",()->{
                File source=new File(work,"restore-"+System.nanoTime()+".txt");byte[] bytes="restore 日本語 😀".getBytes(StandardCharsets.UTF_8);Files.write(source.toPath(),bytes);
                main(()->{field("remote",false);field("currentPath",work.getPath());((List<FileItem>)field("lastEntries")).clear();((List<FileItem>)field("lastEntries")).add(item(source));((Set<String>)field("selectedPaths")).add(source.getPath());call("moveSelectionToTrash",new Class[]{});});
                File trash=(File)call("trashDir",new Class[]{});File moved=null;long until=System.currentTimeMillis()+10000;
                while(System.currentTimeMillis()<until){File[] found=trash.listFiles((d,n)->n.endsWith("_"+source.getName()));if(found!=null&&found.length==1){moved=found[0];if(new File(moved.getPath()+".meta").exists())break;}Thread.sleep(100);}
                require(moved!=null&&!source.exists(),"trash move");final File trashed=moved;main(()->call("restoreTrashItem",new Class[]{File.class},trashed));
                until=System.currentTimeMillis()+10000;while(!source.exists()&&System.currentTimeMillis()<until)Thread.sleep(100);
                require(source.exists()&&Arrays.equals(Files.readAllBytes(source.toPath()),bytes)&&!trashed.exists(),"restored bytes");
            });
            call("deleteRecursive",new Class[]{File.class},work);
        }catch(Throwable e){failures++;report.append("FAIL setup: "+root(e)+"\n");}
        finally{if(activity!=null)ins.runOnMainSync(()->activity.finish());}
        Bundle result=new Bundle();result.putString("stream",report.toString());result.putInt("failures",failures);ins.finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
}
