package kilas.share;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serves one session's exports on a selected LAN interface. */
public final class SessionShare implements AutoCloseable {
    private static final String PAGE = """
        <!doctype html>
        <html lang="id">
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title>Unduhan MEMORA</title>
        <style>
          * { box-sizing: border-box; }
          body { background: #0f1919; color: #f1f9f2; font: 16px/1.5 system-ui, sans-serif; margin: 0; }
          main { max-width: 32rem; margin: 8vh auto; padding: 1.5rem; }
          h1 { font-size: 2rem; line-height: 1.15; margin: .5rem 0 1rem; }
          p { color: #b3ccc1; }
          a { display: flex; align-items: center; justify-content: space-between; gap: .75rem;
              padding: .9rem 1.15rem; margin: .65rem 0; border-radius: .9rem;
              background: #a8edca; color: #0f1919; font-weight: 700; text-decoration: none; }
          a:focus-visible { outline: 3px solid #f6d092; outline-offset: 3px; }
          small { font-size: .8rem; font-weight: 500; }
        </style>
        <main>
          <strong>MEMORA</strong>
          <h1>Unduh hasil sesi</h1>
          <a href="foto.png" download>Foto <small>PNG</small></a>
          <a href="video-frame.gif" download>Video frame <small>GIF</small></a>
          <a href="timelapse.mp4" download>Timelapse <small>MP4</small></a>
          <!--VIDEO_LINK-->
          <p>Tautan aktif selama hasil sesi masih dibuka di MEMORA.</p>
        </main>
        </html>
        """;

    private final HttpServer server;
    private final ExecutorService connections;
    private final String url;
    private final BufferedImage qr;

    private SessionShare(HttpServer server, ExecutorService connections, String url, BufferedImage qr) {
        this.server = server;
        this.connections = connections;
        this.url = url;
        this.qr = qr;
    }

    /** The files must be supplied as PNG, GIF, timelapse MP4, and optionally camera MP4. */
    public static SessionShare start(List<Path> files) throws IOException {
        if (files.size() < 3 || files.size() > 4
            || files.stream().anyMatch(file -> !Files.isRegularFile(file) || !Files.isReadable(file))) {
            throw new IOException("Berkas hasil harus tersedia untuk berbagi.");
        }
        var address = findLanAddress();
        String base = "/" + UUID.randomUUID() + "/";
        var filesByRoute = new java.util.HashMap<>(Map.of(
            base + "foto.png", new Download(files.get(0), "memora-foto.png", "image/png"),
            base + "video-frame.gif", new Download(files.get(1), "memora-video-frame.gif", "image/gif"),
            base + "timelapse.mp4", new Download(files.get(2), "memora-timelapse.mp4", "video/mp4")
        ));
        if (files.size() == 4) {
            filesByRoute.put(base + "cuplikan.mp4", new Download(files.get(3), "memora-cuplikan.mp4", "video/mp4"));
        }
        HttpServer server = HttpServer.create(new InetSocketAddress(address, 0), 12);
        ExecutorService connections = Executors.newFixedThreadPool(3, action -> {
            Thread thread = new Thread(action, "memora-download");
            thread.setDaemon(true);
            return thread;
        });
        try {
            String url = "http://" + address.getHostAddress() + ":" + server.getAddress().getPort() + base;
            BufferedImage qr = makeQr(url);
            server.setExecutor(connections);
            server.createContext(base, exchange -> serve(exchange, base, filesByRoute));
            server.start();
            return new SessionShare(server, connections, url, qr);
        } catch (IOException | RuntimeException error) {
            server.stop(0);
            connections.shutdownNow();
            throw error;
        }
    }

    public String url() {
        return url;
    }

    public BufferedImage qr() {
        return qr;
    }

    @Override
    public void close() {
        server.stop(0);
        connections.shutdownNow();
    }

    private static Inet4Address findLanAddress() throws IOException {
        var candidates = NetworkInterface.networkInterfaces().filter(network -> {
            try {
                return network.isUp() && !network.isLoopback() && !network.isVirtual();
            } catch (IOException ignored) {
                return false;
            }
        }).flatMap(network -> {
            String description = (network.getName() + " " + network.getDisplayName()).toLowerCase(Locale.ROOT);
            boolean virtual = List.of("virtual", "vbox", "vmware", "wsl", "vpn", "tunnel", "tun0", "tap0", "tailscale",
                "hyper-v", "wireguard", "wi-fi direct").stream().anyMatch(description::contains);
            return network.inetAddresses().filter(Inet4Address.class::isInstance).map(Inet4Address.class::cast)
                .filter(address -> !address.isLoopbackAddress() && !address.isLinkLocalAddress()
                    && !address.isAnyLocalAddress() && !address.isMulticastAddress())
                .map(address -> new NetworkAddress(address, virtual));
        }).toList();
        InetAddress preferred = defaultRoute();
        return candidates.stream()
            .max(Comparator.comparingInt(candidate -> (candidate.virtual() ? 0 : 4)
                + (candidate.address().isSiteLocalAddress() ? 2 : 0)
                + (candidate.address().equals(preferred) ? 1 : 0)))
            .map(NetworkAddress::address)
            .orElseThrow(() -> new IOException("Sambungkan komputer ke Wi-Fi atau jaringan lokal untuk membuat kode QR."));
    }

    private static InetAddress defaultRoute() {
        try (DatagramSocket route = new DatagramSocket()) {
            // Asking the OS for a route does not send a packet.
            route.connect(new InetSocketAddress("192.0.2.1", 9));
            return route.getLocalAddress();
        } catch (IOException ignored) {
            return null;
        }
    }

    private static BufferedImage makeQr(String url) throws IOException {
        BitMatrix matrix;
        try {
            matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 256, 256);
        } catch (WriterException error) {
            throw new IOException("Kode QR tidak dapat dibuat.", error);
        }
        BufferedImage image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                image.setRGB(x, y, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        return image;
    }

    private static void serve(HttpExchange exchange, String base, Map<String, Download> downloads) throws IOException {
        try (exchange) {
            var headers = exchange.getResponseHeaders();
            headers.set("Cache-Control", "no-store");
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("Referrer-Policy", "no-referrer");
            String method = exchange.getRequestMethod();
            boolean head = method.equals("HEAD");
            if (!head && !method.equals("GET")) {
                headers.set("Allow", "GET, HEAD");
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            String path = exchange.getRequestURI().getRawPath();
            if (path.equals(base)) {
                String video = downloads.containsKey(base + "cuplikan.mp4")
                    ? "<a href=\"cuplikan.mp4\" download>Cuplikan kamera <small>MP4</small></a>" : "";
                byte[] page = PAGE.replace("<!--VIDEO_LINK-->", video).getBytes(StandardCharsets.UTF_8);
                headers.set("Content-Type", "text/html; charset=utf-8");
                headers.set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'");
                respond(exchange, head, page.length);
                if (!head) {
                    exchange.getResponseBody().write(page);
                }
                return;
            }
            Download download = downloads.get(path);
            if (download == null || !Files.isRegularFile(download.file())) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            headers.set("Content-Type", download.contentType());
            headers.set("Content-Disposition", "attachment; filename=\"" + download.name() + "\"");
            respond(exchange, head, Files.size(download.file()));
            if (!head) {
                Files.copy(download.file(), exchange.getResponseBody());
            }
        }
    }

    private static void respond(HttpExchange exchange, boolean head, long size) throws IOException {
        exchange.getResponseHeaders().set("Content-Length", Long.toString(size));
        exchange.sendResponseHeaders(200, head || size == 0 ? -1 : size);
    }

    private record NetworkAddress(Inet4Address address, boolean virtual) {}
    private record Download(Path file, String name, String contentType) {}
}
