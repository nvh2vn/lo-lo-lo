package musicbox;

import java.io.IOException;

/** Kênh gửi APDU tới thẻ. Hiện chỉ có PcscTransport (PC/SC, tới simulator JCIDE hoặc đầu đọc thật). */
public interface CardTransport extends AutoCloseable {
    byte[] transmit(byte[] command) throws IOException;
    @Override void close();
}
