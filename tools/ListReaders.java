import javax.smartcardio.*;
public class ListReaders {
    public static void main(String[] a) throws Exception {
        for (CardTerminal t : TerminalFactory.getDefault().terminals().list())
            System.out.println(t.getName() + " | cardPresent=" + t.isCardPresent());
    }
}
