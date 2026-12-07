package org.cryptoqr.linux;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

final class LinuxCamera implements AutoCloseable {
    // See the frame protocol in cryptoqr-camera.c.
    private static final int JPEG_FRAME = 0x4351524a;
    private static final int GRAY_FRAME = 0x43515247;
    private static final int MAX_FRAME_BYTES = 16 * 1024 * 1024;
    private static final int MAX_FRAME_PIXELS = 3840 * 2160;

    private final Process process;
    private final DataInputStream frames;
    private final AtomicBoolean closed = new AtomicBoolean();

    private LinuxCamera(Process process) {
        this.process = process;
        this.frames = new DataInputStream(process.getInputStream());
    }

    static List<Path> devices() throws IOException {
        List<Path> devices = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(Path.of("/dev"), "video*")) {
            for (Path entry : entries) {
                if (entry.getFileName().toString().matches("video[0-9]+")) {
                    devices.add(entry);
                }
            }
        }
        devices.sort(Comparator.comparingInt((Path path) -> path.toString().length())
                .thenComparing(Path::toString));
        return devices;
    }

    static LinuxCamera open(Path device) throws IOException {
        if (!device.toString().matches("/dev/video[0-9]+")) {
            throw new IOException("Select a camera under /dev/videoN.");
        }
        String helper = helperPath();
        try {
            return new LinuxCamera(new ProcessBuilder(helper, device.toString()).start());
        } catch (IOException error) {
            throw new IOException("Could not start the CryptoQR camera helper.", error);
        }
    }

    private static String helperPath() throws IOException {
        String configured = System.getProperty("cryptoqr.camera.helper");
        if (configured != null) {
            return configured;
        }
        try {
            Path jar = Path.of(LinuxCamera.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path bundled = jar.resolveSibling("../libexec/cryptoqr-camera").normalize();
            if (Files.isExecutable(bundled)) {
                return bundled.toString();
            }
        } catch (URISyntaxException error) {
            throw new IOException("Could not locate the CryptoQR camera helper.", error);
        }
        return "cryptoqr-camera";
    }

    /** Reads one frame from the scanner worker. Returns null when the scan has been stopped. */
    BufferedImage nextFrame() throws IOException {
        try {
            return readFrame();
        } catch (IOException error) {
            if (closed.get()) {
                return null;
            }
            if (error instanceof EOFException) {
                String detail = new String(process.getErrorStream().readNBytes(1024),
                        StandardCharsets.UTF_8).strip();
                if (closed.get()) {
                    return null;
                }
                String message = detail.isEmpty() ? "The camera stream stopped." : detail;
                throw new IOException(message, error);
            }
            throw error;
        }
    }

    private BufferedImage readFrame() throws IOException {
        IOException lastDecodeError = null;
        for (int attempt = 0; attempt < 8 && !closed.get(); attempt++) {
            int kind = frames.readInt();
            int width = frames.readInt();
            int height = frames.readInt();
            int length = frames.readInt();
            if (width <= 0 || width > 4096 || height <= 0 || height > 4096
                    || width * height > MAX_FRAME_PIXELS || length <= 0
                    || length > MAX_FRAME_BYTES) {
                throw new IOException("The camera returned an invalid frame size.");
            }
            if (kind == GRAY_FRAME && length == width * height) {
                BufferedImage gray = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
                byte[] pixels = ((DataBufferByte) gray.getRaster().getDataBuffer()).getData();
                frames.readFully(pixels);
                return gray;
            }
            if (kind != JPEG_FRAME) {
                throw new IOException("The camera returned an invalid frame format.");
            }
            byte[] jpeg = new byte[length];
            frames.readFully(jpeg);
            try {
                return decodeJpeg(jpeg, width, height);
            } catch (IOException error) {
                lastDecodeError = error;
            }
        }
        if (closed.get()) {
            return null;
        }
        throw new IOException("Could not decode frames from the camera.", lastDecodeError);
    }

    private static BufferedImage decodeJpeg(byte[] jpeg, int width, int height) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("JPEG");
        if (!readers.hasNext()) {
            throw new IOException("The JPEG reader is unavailable.");
        }
        ImageReader reader = readers.next();
        try (MemoryCacheImageInputStream input =
                     new MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
            reader.setInput(input, true, true);
            if (reader.getWidth(0) != width || reader.getHeight(0) != height) {
                throw new IOException("The camera returned unexpected JPEG dimensions.");
            }
            return reader.read(0);
        } finally {
            reader.dispose();
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            process.destroyForcibly();
        }
    }
}
