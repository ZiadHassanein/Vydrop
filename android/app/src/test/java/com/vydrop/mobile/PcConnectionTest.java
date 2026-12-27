package com.vydrop.mobile;

import java.io.*;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=29)
public class PcConnectionTest {
    private static final String pin = "abcdef0123456789".repeat(4);
    private static final String valid = "vydrop://pair?host=192.168.0.45&port=50001&pin=" + pin + "&token=" + pin.substring(0,32);

    @Test public void onlyExplicitPrivatePairingCodesAreAccepted() {
        var pair = PcConnection.parse(valid);
        assertEquals("192.168.0.45", pair.host());
        assertEquals(50001, pair.port());
        assertFalse(pair.toString().contains(pair.token()));
        for (String host : new String[]{"127.0.0.1","0.0.0.0","example.com","10.0.0.300","172.32.1.1",
                "192.168.1.010","169.254.1.1","192.168.2.4@public.net","192.168.0.1%00"})
            assertThrows(IllegalArgumentException.class,() -> PcConnection.parse(valid.replace("192.168.0.45",host)));
        assertThrows(IllegalArgumentException.class,() -> PcConnection.parse(valid+"&port=8000"));
        assertThrows(IllegalArgumentException.class,() -> PcConnection.parse(valid.replace("50001","80")));
        assertThrows(IllegalArgumentException.class,() -> PcConnection.parse(valid.replace(pin,"bad")));
        assertThrows(IllegalArgumentException.class,() -> PcConnection.parse(valid.replace("vydrop://","https://")));
    }

    @Test public void noLinkUntilPaired() throws Exception {
        try (PcConnection channel = new PcConnection(PcConnection.parse(valid))) {
            assertThrows(IOException.class, () -> channel.send("https://example.org/a","QUICK"));
        }
    }

    @Test public void selectedRangeRetainsFolderAndChecksOutputDuration() {
        var clip = DownloadSpec.DEFAULT.withClip(2250,3750);
        assertEquals(clip, DownloadSpec.decode(clip.encode()));
        assertEquals(3750,clip.withFolder("Clips").endMs());
        assertTrue(ClipExport.validLength(clip,1504));
        assertFalse(ClipExport.validLength(clip,6000));
        assertFalse(ClipExport.validLength(clip,300));
        var args = ClipExport.arguments(new File("film.mp4"),new File("clip.mp4"),clip);
        assertEquals("2.250",args.get(args.indexOf("-ss")+1));
        assertEquals("1.500",args.get(args.indexOf("-t")+1));
        assertNotEquals(clip.key(),DownloadSpec.DEFAULT.key());
        assertThrows(IllegalArgumentException.class,() -> clip.withClip(2000,500));
        assertThrows(IllegalArgumentException.class,() -> clip.withClip(-1000,1000));
    }

    @Test public void windowsReceiverInterop() throws Exception {
        String exe = System.getenv("VYDROP_WPF_FIXTURE");
        if (exe == null) {
            org.junit.Assume.assumeTrue("Run with the Windows receiver harness",false);
            return;
        }
        File directory = Files.createTempDirectory("vydrop-interop").toFile();
        File code = new File(directory,"pair.txt");
        File received = new File(directory,"received.txt");
        String url = "https://www.youtube.com/watch?v=jNQXAC9IVRw";
        for (boolean invalid : new boolean[]{true,false}) {
            Files.deleteIfExists(code.toPath());
            Process server = new ProcessBuilder(exe,"--handoff-fixture",directory.getAbsolutePath())
                    .redirectErrorStream(true).redirectOutput(new File(directory,"fixture.log")).start();
            try {
                for (int i=0; i<500 && server.isAlive() && !code.isFile();i++) Thread.sleep(50);
                assertTrue("Windows test receiver did not start",code.isFile());
                String uri = Files.readString(code.toPath()).replace("127.0.0.1","192.168.0.45");
                var details = PcConnection.parse(uri);
                // The public URI parser rejects loopback. The test injects only the local endpoint.
                var endpoint = new PcConnection.Pair("127.0.0.1",details.port(), invalid ? pin : details.pin(),details.token());
                try (var channel = new PcConnection(endpoint)) {
                    if (invalid) {
                        assertThrows(javax.net.ssl.SSLException.class, channel::connect);
                        assertFalse(received.exists());
                    } else {
                        assertFalse(channel.connect().trim().isEmpty());
                        assertTrue(channel.send(url,"HD"));
                        assertTrue(server.waitFor(10, TimeUnit.SECONDS));
                        assertEquals(0, server.exitValue());
                        assertEquals(url+"\nHD",Files.readString(received.toPath()));
                    }
                }
            } finally {
                if (server.isAlive()) server.destroyForcibly().waitFor(10,TimeUnit.SECONDS);
                Files.deleteIfExists(code.toPath());
            }
        }
    }
}
