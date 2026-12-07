#define _POSIX_C_SOURCE 200809L

#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <time.h>
#include <unistd.h>

#include <linux/videodev2.h>

#define CAPTURE_BUFFERS 3
#define MAX_FRAME_BYTES (16U * 1024U * 1024U)
#define MAX_FRAME_PIXELS (3840U * 2160U)

struct mapped_buffer {
    void *data;
    size_t size;
};

static int camera_ioctl(int camera, unsigned long request, void *argument) {
    int result;
    do {
        result = ioctl(camera, request, argument);
    } while (result == -1 && errno == EINTR);
    return result;
}

static int camera_error(const char *message) {
    perror(message);
    return EXIT_FAILURE;
}

static int choose_format(int camera, struct v4l2_pix_format *selected) {
    const uint32_t formats[] = {
        V4L2_PIX_FMT_MJPEG, V4L2_PIX_FMT_JPEG,
        V4L2_PIX_FMT_YUYV, V4L2_PIX_FMT_UYVY, V4L2_PIX_FMT_GREY
    };
    for (size_t i = 0; i < sizeof(formats) / sizeof(formats[0]); ++i) {
        const int jpeg = formats[i] == V4L2_PIX_FMT_MJPEG || formats[i] == V4L2_PIX_FMT_JPEG;
        struct v4l2_format format = {
            .type = V4L2_BUF_TYPE_VIDEO_CAPTURE,
            .fmt.pix = {
                .width = jpeg ? 1280 : 640,
                .height = jpeg ? 720 : 480,
                .pixelformat = formats[i],
                .field = V4L2_FIELD_ANY
            }
        };
        if (camera_ioctl(camera, VIDIOC_S_FMT, &format) == -1) {
            if (errno != EINVAL) {
                return -1;
            }
            continue;
        }
        if (format.fmt.pix.pixelformat == formats[i] &&
                format.fmt.pix.width > 0 && format.fmt.pix.height > 0 &&
                format.fmt.pix.width <= 4096 && format.fmt.pix.height <= 4096 &&
                format.fmt.pix.width * format.fmt.pix.height <= MAX_FRAME_PIXELS) {
            *selected = format.fmt.pix;
            return 0;
        }
    }
    return 1;
}

static void write_u32(unsigned char *output, uint32_t value) {
    output[0] = (unsigned char)(value >> 24);
    output[1] = (unsigned char)(value >> 16);
    output[2] = (unsigned char)(value >> 8);
    output[3] = (unsigned char)value;
}

/* Each frame has a 16-byte header followed by JPEG bytes or packed luma bytes. */
static int send_frame(int jpeg, uint32_t width, uint32_t height,
                      const void *payload, uint32_t size) {
    unsigned char header[16] = { 'C', 'Q', 'R', jpeg ? 'J' : 'G' };
    write_u32(header + 4, width);
    write_u32(header + 8, height);
    write_u32(header + 12, size);
    if (fwrite(header, 1, sizeof(header), stdout) != sizeof(header) ||
            fwrite(payload, 1, size, stdout) != size) {
        return -1;
    }
    return fflush(stdout);
}

static void copy_luma(const struct v4l2_pix_format *format, const unsigned char *source,
                      unsigned char *luma, size_t step, size_t offset) {
    for (uint32_t y = 0; y < format->height; ++y) {
        const unsigned char *row = source + (size_t)y * format->bytesperline;
        for (uint32_t x = 0; x < format->width; ++x) {
            *luma++ = row[x * step + offset];
        }
    }
}

static int stream_frames(int camera, const struct v4l2_pix_format *format,
                         const struct mapped_buffer *buffers, uint32_t count,
                         unsigned char *luma) {
    const size_t step = format->pixelformat == V4L2_PIX_FMT_GREY ? 1 : 2;
    const size_t offset = format->pixelformat == V4L2_PIX_FMT_UYVY ? 1 : 0;
    struct pollfd ready = { .fd = camera, .events = POLLIN };
    for (;;) {
        int result = poll(&ready, 1, 6000);
        if (result == -1 && errno == EINTR) {
            continue;
        }
        if (result == 0) {
            fputs("The camera did not deliver a frame within six seconds.\n", stderr);
            return EXIT_FAILURE;
        }
        if (result == -1) {
            return camera_error("Waiting for camera frames");
        }
        if ((ready.revents & POLLIN) == 0) {
            fputs("The camera stopped delivering frames.\n", stderr);
            return EXIT_FAILURE;
        }
        struct v4l2_buffer frame = {
            .type = V4L2_BUF_TYPE_VIDEO_CAPTURE,
            .memory = V4L2_MEMORY_MMAP
        };
        if (camera_ioctl(camera, VIDIOC_DQBUF, &frame) == -1) {
            if (errno == EAGAIN) {
                continue;
            }
            return camera_error("Reading a camera frame");
        }
        if (frame.index >= count || frame.bytesused > buffers[frame.index].size) {
            fputs("The camera returned an invalid buffer.\n", stderr);
            return EXIT_FAILURE;
        }

        if ((frame.flags & V4L2_BUF_FLAG_ERROR) == 0 &&
                frame.bytesused > 0 && frame.bytesused <= MAX_FRAME_BYTES) {
            const void *payload = buffers[frame.index].data;
            if (luma == NULL) {
                result = send_frame(1, format->width, format->height, payload, frame.bytesused);
            } else if (frame.bytesused >= (size_t)(format->height - 1) * format->bytesperline
                    + format->width * step) {
                copy_luma(format, payload, luma, step, offset);
                result = send_frame(0, format->width, format->height, luma,
                                    format->width * format->height);
            } else {
                result = 0;
            }
            if (result != 0) {
                return camera_error("Sending a camera frame");
            }
        }
        if (camera_ioctl(camera, VIDIOC_QBUF, &frame) == -1) {
            return camera_error("Requeuing a camera buffer");
        }
    }
}

static int capture(int camera, const struct v4l2_pix_format *format) {
    struct v4l2_requestbuffers request = {
        .count = CAPTURE_BUFFERS,
        .type = V4L2_BUF_TYPE_VIDEO_CAPTURE,
        .memory = V4L2_MEMORY_MMAP
    };
    if (camera_ioctl(camera, VIDIOC_REQBUFS, &request) == -1) {
        return camera_error("Allocating camera buffers");
    }
    if (request.count == 0) {
        fputs("The camera did not allocate any buffers.\n", stderr);
        return EXIT_FAILURE;
    }

    /* On process exit the kernel releases the mappings and stops the stream. */
    struct mapped_buffer buffers[CAPTURE_BUFFERS];
    uint32_t count = request.count < CAPTURE_BUFFERS ? request.count : CAPTURE_BUFFERS;
    for (uint32_t index = 0; index < count; ++index) {
        struct v4l2_buffer buffer = {
            .index = index,
            .type = V4L2_BUF_TYPE_VIDEO_CAPTURE,
            .memory = V4L2_MEMORY_MMAP
        };
        if (camera_ioctl(camera, VIDIOC_QUERYBUF, &buffer) == -1) {
            return camera_error("Querying a camera buffer");
        }
        buffers[index].data = mmap(NULL, buffer.length, PROT_READ | PROT_WRITE,
                                   MAP_SHARED, camera, buffer.m.offset);
        buffers[index].size = buffer.length;
        if (buffers[index].data == MAP_FAILED) {
            return camera_error("Mapping a camera buffer");
        }
        if (camera_ioctl(camera, VIDIOC_QBUF, &buffer) == -1) {
            return camera_error("Queuing a camera buffer");
        }
    }
    unsigned char *luma = NULL;
    if (format->pixelformat != V4L2_PIX_FMT_MJPEG && format->pixelformat != V4L2_PIX_FMT_JPEG) {
        const uint32_t step = format->pixelformat == V4L2_PIX_FMT_GREY ? 1 : 2;
        if (format->bytesperline < format->width * step) {
            fputs("The camera reported an invalid row stride.\n", stderr);
            return EXIT_FAILURE;
        }
        luma = malloc(format->width * format->height);
        if (luma == NULL) {
            return camera_error("Allocating a grayscale frame");
        }
    }
    int type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    if (camera_ioctl(camera, VIDIOC_STREAMON, &type) == -1) {
        free(luma);
        return camera_error("Starting camera capture");
    }
    const int result = stream_frames(camera, format, buffers, count, luma);
    free(luma);
    return result;
}

int main(int argc, char **argv) {
    if (argc != 2) {
        fputs("Usage: cryptoqr-camera /dev/videoN\n", stderr);
        return EXIT_FAILURE;
    }
    int camera = open(argv[1], O_RDWR | O_NONBLOCK | O_CLOEXEC);
    if (camera == -1) {
        return camera_error("Opening the camera");
    }
    struct v4l2_capability caps = { 0 };
    if (camera_ioctl(camera, VIDIOC_QUERYCAP, &caps) == -1) {
        return camera_error("Querying camera capabilities");
    }
    uint32_t features = (caps.capabilities & V4L2_CAP_DEVICE_CAPS) != 0
                        ? caps.device_caps : caps.capabilities;
    if ((features & V4L2_CAP_VIDEO_CAPTURE) == 0 || (features & V4L2_CAP_STREAMING) == 0) {
        fputs("Select a V4L2 streaming video capture device.\n", stderr);
        return EXIT_FAILURE;
    }
    struct v4l2_pix_format format;
    const int selection = choose_format(camera, &format);
    if (selection < 0) {
        return camera_error("Configuring the camera");
    }
    if (selection > 0) {
        fputs("The camera offers no supported MJPEG, YUYV, UYVY or grayscale format.\n", stderr);
        return EXIT_FAILURE;
    }
    return capture(camera, &format);
}
