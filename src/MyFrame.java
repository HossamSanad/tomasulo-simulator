import javax.swing.*;

// Base window of the GUI: closing it ends the program.
public class MyFrame extends JFrame {

    public MyFrame()
    {
        this.setVisible(false);
        this.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE); // to close the frame.
    }
}
