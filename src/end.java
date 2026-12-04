import javax.swing.*;
import java.awt.*;

// The text output window: everything in Main.output up to the current
// cycle, the same text the console mode prints. The main window opens it
// with the "Text trace" button.
public class end extends MyFrame  {

    public end()
    {
        this.setLayout(new BorderLayout());
        this.setTitle("Text trace, cycles 1 to " + Main.cyclesDone());
        // closing this window must not end the program, the main window stays
        this.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        JTextArea text = new JTextArea();
        text.setEditable(false);
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        text.setMargin(new Insets(6, 8, 6, 8));
        text.setText(Main.output.isEmpty() ? "No cycle has run yet." : String.join("\n", Main.output));
        text.setCaretPosition(0);

        getContentPane().add(new JScrollPane(text), BorderLayout.CENTER);

        this.setSize(new Dimension(720, 700));
        this.setLocationByPlatform(true);
        this.setVisible(true);
    }

}
