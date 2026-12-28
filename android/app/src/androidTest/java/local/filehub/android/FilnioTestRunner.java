package local.filehub.android;

import android.app.Instrumentation;
import android.app.Activity;
import android.os.Bundle;
import java.io.*;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.Arrays;
import javax.net.ssl.TrustManagerFactory;
import org.json.JSONObject;

/** Instrumented integration tests using disposable protocol servers, never personal files. */
public final class FilnioTestRunner extends Instrumentation {
    private Bundle arguments;
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); this.arguments=arguments; start(); }
    @Override public void onStart() {
        if (arguments != null && "legacy-storage".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runLegacyStorage(); return;
        }
        if (arguments != null && "release-ui".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runReleaseUi(); return;
        }
        if (arguments != null && "reader-response".equals(arguments.getString("suite"))) {
            new ReaderResponseTests(this).run(); return;
        }
        if (arguments != null && "bookshelf-ux".equals(arguments.getString("suite"))) {
            new BookshelfUxTests(this).run(arguments.getString("phase", "full")); return;
        }
        if (arguments != null && "shelf-hierarchy".equals(arguments.getString("suite"))) {
            new ShelfHierarchyTests(this).run(); return;
        }
        if (arguments != null && "playback-experience".equals(arguments.getString("suite"))) {
            new PlaybackExperienceTests(this).run(arguments.getString("phase", "full")); return;
        }
        if (arguments != null && "read-cancellation".equals(arguments.getString("suite"))) {
            new ReadCancellationTests(this).run(); return;
        }
        if (arguments != null && "book-tap".equals(arguments.getString("suite"))) {
            new BookTapTests(this).run(); return;
        }
        if (arguments != null && "drive-renewal".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runDriveRenewal(); return;
        }
        if (arguments != null && "review-screens".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).captureFileBrowser(arguments.getString("path")); return;
        }
        if (arguments != null && "workspace".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runWorkspace(Integer.parseInt(arguments.getString("ftpPort", "28321")),
                arguments.getString("folder", "FILNIO-Workspace")); return;
        }
        if (arguments != null && "bottom-bar".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runBottomBar(); return;
        }
        if (arguments != null && "search-ux".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runSearchUx(); return;
        }
        if (arguments != null && "connection-form".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runConnectionForm(); return;
        }
        if (arguments != null && "sftp-identity".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runSftpIdentity(arguments); return;
        }
        if (arguments != null && "drive".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runDrive(); return;
        }
        if (arguments != null && "security-input".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runSecurityInput(); return;
        }
        if (arguments != null && "upgrade-profile".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).runUpgradeProfile(arguments.getString("stage")); return;
        }
        if (arguments != null && "extended".equals(arguments.getString("suite"))) {
            new FilnioExtendedTests(this).run(); return;
        }
        Bundle result = new Bundle();
        StringBuilder report = new StringBuilder();
        int failures = 0;
        try {
            File cache = getTargetContext().getFilesDir();
            JSONObject c = new JSONObject(new String(Files.readAllBytes(new File(cache, "qa.json").toPath()), "UTF-8"));
            int payloadMiB = Integer.parseInt(arguments == null ? "16" : arguments.getString("mib", "16"));
            byte[] payload = new byte[payloadMiB * 1024 * 1024 + 33];
            for (int i=0;i<payload.length;i++) payload[i]=(byte)(i*37);
            File source = new File(cache,"qa-source.bin"), output = new File(cache,"qa-output.bin");
            Files.write(source.toPath(),payload);
            String selected = arguments == null ? null : arguments.getString("protocol");
            boolean testFtps = selected == null || "ftps".equals(selected);
            javax.net.ssl.TrustManager fixtureTrust = null;
            if (testFtps) {
                KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType());
                trust.load(null);
                try (InputStream in = new FileInputStream(new File(cache,"qa-ca.pem"))) {
                    trust.setCertificateEntry("fixture",CertificateFactory.getInstance("X.509").generateCertificate(in));
                }
                TrustManagerFactory tm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                tm.init(trust);
                fixtureTrust = tm.getTrustManagers()[0];
            }
            for (String protocol : new String[]{"sftp","ftp","ftps","smb"}) {
                if (arguments != null && arguments.containsKey("protocol") && !protocol.equals(arguments.getString("protocol"))) continue;
                RemoteClient client = protocol.equals("smb") ? new SmbClient() : protocol.equals("sftp") ? new SftpClient((h, port, fp) -> fp.equals(c.getString("sftpFingerprint"))) : new FtpClient(protocol.equals("ftps"),fixtureTrust);
                String dir = (protocol.equals("smb") ? "/QA" : "") + "/android-"+System.nanoTime();
                try {
                    client.connect(c.getString("host"),c.getInt(protocol),c.getString("username"),c.getString("password"),"","");
                    require(client.list("/").stream().anyMatch(f -> !protocol.equals("smb") || f.name.equalsIgnoreCase("QA")) || !protocol.equals("smb"),"share listing");
                    client.mkdir(dir);
                    require(client.isDirectory(dir),"mkdir/stat");
                    String target=dir+"/日本語 file.bin";
                    client.upload(source.getPath(),target);
                    require(client.list(dir).stream().anyMatch(f->f.name.equals("日本語 file.bin")),"unicode list");
                    require(client.stat(target).size==payload.length,"size");
                    client.download(target,output.getPath());
                    require(Arrays.equals(payload,Files.readAllBytes(output.toPath())),"round trip bytes");
                    ByteArrayOutputStream range=new ByteArrayOutputStream();
                    client.copyRange(target,range,123,4097);
                    require(Arrays.equals(Arrays.copyOfRange(payload,123,4220),range.toByteArray()),"range bytes");
                    boolean interrupted=false;
                    try {
                        client.download(target,output.getPath(),(transferred,total)->{if(transferred>=128*1024)client.close();},payload.length);
                    } catch (Exception expected) { interrupted=true; }
                    require(interrupted,"disconnected download must report failure");
                    client.connect(c.getString("host"),c.getInt(protocol),c.getString("username"),c.getString("password"),"","");
                    client.download(target,output.getPath());
                    require(Arrays.equals(payload,Files.readAllBytes(output.toPath())),"retry after interruption bytes");
                    String renamed=dir+"/renamed.bin";
                    client.rename(target,renamed);
                    require(client.list(dir).stream().anyMatch(f->f.name.equals("renamed.bin")),"rename");
                    client.delete(renamed,false); client.delete(dir,true);
                    require(!client.list(protocol.equals("smb")?"/QA":"/").stream().anyMatch(f->f.path.equals(dir)),"delete");
                    client.close();
                    client.connect(c.getString("host"),c.getInt(protocol),c.getString("username"),c.getString("password"),"","");
                    client.list(protocol.equals("smb")?"/QA":"/");
                    report.append("PASS "+protocol+": list, mkdir, unicode, "+payloadMiB+" MiB upload/download, byte equality, range, interruption/retry, rename, delete, reconnect\n");
                    client.close();
                    boolean rejected = false;
                    try {
                        client.connect(c.getString("host"),c.getInt(protocol),c.getString("username"),c.getString("password")+"-invalid","","");
                        client.list(protocol.equals("smb")?"/QA":"/");
                    } catch (Exception expected) { rejected = true; }
                    require(rejected, "invalid credentials accepted");
                    report.append("PASS "+protocol+": invalid credentials rejected\n");
                } catch(Exception ex) { failures++; report.append("FAIL "+protocol+": "+ex.getClass().getSimpleName()+" "+ex.getMessage()+"\n"); android.util.Log.e("FILNIOQA", protocol, ex); }
                finally { client.close(); }
            }
            if (testFtps) {
                RemoteClient tls = new FtpClient(true);
                try {
                    tls.connect(c.getString("host"),c.getInt("ftps"),c.getString("username"),c.getString("password"),"","");
                    failures++;
                    report.append("FAIL untrusted TLS accepted\n");
                } catch (javax.net.ssl.SSLHandshakeException expected) {
                    boolean certificateError = false;
                    for (Throwable cause = expected; cause != null; cause = cause.getCause()) {
                        if (cause instanceof java.security.cert.CertificateException) certificateError = true;
                    }
                    if (!certificateError) throw expected;
                    report.append("PASS untrusted TLS rejected\n");
                } finally { tls.close(); }
            }
            source.delete();output.delete();
        } catch(Exception ex) { failures++;report.append("FAIL setup: "+ex+"\n"); }
        result.putString("stream",report.toString()); result.putInt("failures",failures);
        finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    private void require(boolean ok,String operation) throws IOException {if(!ok)throw new IOException(operation);}
}
