package musicbox;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.smartcardio.Card;
import javax.smartcardio.CardException;
import javax.smartcardio.CardTerminal;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.TerminalFactory;

/** PC/SC qua javax.smartcardio. Với JCIDE: đầu đọc "JAVACOS Virtual Contact Reader". */
public final class PcscTransport implements CardTransport {
    private final Card card;

    public PcscTransport(String readerName) throws IOException {
        try {
            CardTerminal t = TerminalFactory.getDefault().terminals().getTerminal(readerName);
            if (t == null) throw new IOException("Không thấy đầu đọc: " + readerName);
            if (!t.isCardPresent()) throw new IOException("Chưa có thẻ trong đầu đọc (simulator JCIDE đã chạy chưa?)");
            card = t.connect("*");
        } catch (CardException e) { throw new IOException("Lỗi PC/SC: " + e.getMessage(), e); }
    }

    public static List<String> readers() throws IOException {
        try {
            List<String> names = new ArrayList<>();
            for (CardTerminal t : TerminalFactory.getDefault().terminals().list()) names.add(t.getName());
            // simulator JCIDE: chỉ đầu đọc "Contact" (không phải "Contactless") dùng được; đưa lên đầu vì thứ tự hệ thống không cố định
            names.sort(java.util.Comparator.comparing((String n) -> n.contains("Contactless")));
            return names;
        } catch (CardException e) { throw new IOException("Không liệt kê được đầu đọc: " + e.getMessage(), e); }
    }

    @Override public byte[] transmit(byte[] command) throws IOException {
        try { return card.getBasicChannel().transmit(new CommandAPDU(command)).getBytes(); }
        catch (CardException e) { throw new IOException("Lỗi gửi APDU: " + e.getMessage(), e); }
    }

    @Override public void close() { try { card.disconnect(false); } catch (CardException ignored) { } }
}
