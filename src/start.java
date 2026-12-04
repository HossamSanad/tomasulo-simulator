import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumnModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

// GUI entry point and the main window.
//
//   java -cp out start [program]      the program defaults to test.txt
//
// The window shows the program, the instruction timing table, the stations
// and buffers, the register status and the memory cells in use. "Step" runs
// one clock cycle with Main.step(), the same method the console mode uses,
// and then copies the state of Main into the tables. The window keeps no
// simulation state of its own.
public class start extends MyFrame implements ActionListener {

    static String program = Hello.DEFAULT_PROGRAM;

    // cells that changed in the last cycle, and the row of the program view
    // that is issued next
    static final Color CHANGED = new Color(255, 236, 150);
    static final Color NEXT_LINE = new Color(214, 232, 255);

    JButton openButton = new JButton("Open program...");
    JButton stepButton = new JButton("Step");
    JButton runButton = new JButton("Run to end");
    JButton resetButton = new JButton("Reset");
    JButton traceButton = new JButton("Text trace");

    JLabel cycleLabel = new JLabel();
    JLabel statusLabel = new JLabel();
    JLabel configLabel = new JLabel();

    DefaultListModel<String> programLines = new DefaultListModel<>();
    JList<String> programView = new JList<>(programLines);
    JTextArea eventsView = new JTextArea();
    JPanel eventsPanel;

    StateTable timing = new StateTable("#", "Instruction", "Station", "Issue", "Exec start", "Exec end", "Write", "State");
    StateTable addStations = new StateTable("Name", "Busy", "Op", "Vj", "Vk", "Qj", "Qk", "Time left", "Instruction");
    StateTable mulStations = new StateTable("Name", "Busy", "Op", "Vj", "Vk", "Qj", "Qk", "Time left", "Instruction");
    StateTable loadBuffers = new StateTable("Name", "Busy", "Address", "Time left", "Instruction");
    StateTable storeBuffers = new StateTable("Name", "Busy", "Address", "V", "Q", "Time left", "Instruction");
    // the 32 registers in two halves side by side, so that all fit without scrolling
    StateTable registerStatus = new StateTable("Reg", "Qi", "Value", "Reg", "Qi", "Value");
    StateTable memoryCells = new StateTable("Address", "Value");

    int nextLine = 0; // file line of the instruction that is issued next, 0 if none

    public start()
    {
        this.setTitle("Tomasulo simulator");
        this.setLayout(new BorderLayout());

        this.add(toolBar(), BorderLayout.NORTH);
        this.add(leftColumn(), BorderLayout.WEST);
        this.add(centerColumn(), BorderLayout.CENTER);
        this.add(rightColumn(), BorderLayout.EAST);

        configLabel.setBorder(new EmptyBorder(4, 10, 6, 10));
        this.add(configLabel, BorderLayout.SOUTH);

        // Enter runs one cycle
        this.getRootPane().setDefaultButton(stepButton);

        this.setSize(new Dimension(1280, 800));
        this.setMinimumSize(new Dimension(1000, 640));
        this.setLocationRelativeTo(null);
        refresh(false);
    }

    private JComponent toolBar()
    {
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        for (JButton b : new JButton[] { openButton, stepButton, runButton, resetButton, traceButton }) {
            b.addActionListener(this);
            b.setFocusable(false);
            buttons.add(b);
        }
        openButton.setToolTipText("Load a program file");
        stepButton.setToolTipText("Run one clock cycle (Enter)");
        runButton.setToolTipText("Run until every instruction has written its result");
        resetButton.setToolTipText("Read the program and config.txt again and go back to cycle 0");
        traceButton.setToolTipText("Show the cycles so far as text, like the console mode");

        cycleLabel.setFont(cycleLabel.getFont().deriveFont(Font.BOLD, 20f));
        JPanel state = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        state.add(statusLabel);
        state.add(cycleLabel);

        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(new EmptyBorder(8, 6, 6, 8));
        bar.add(buttons, BorderLayout.WEST);
        bar.add(state, BorderLayout.EAST);
        return bar;
    }

    private JComponent leftColumn()
    {
        programView.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        programView.setFocusable(false);
        programView.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, value, index, false, false);
                boolean next = index + 1 == nextLine;
                setText(String.format("%s%2d  %s", next ? ">" : " ", index + 1, value));
                setBackground(next ? NEXT_LINE : list.getBackground());
                return this;
            }
        });

        eventsView.setEditable(false);
        eventsView.setFocusable(false);
        eventsView.setLineWrap(true);
        eventsView.setWrapStyleWord(true);
        eventsView.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        eventsView.setMargin(new Insets(4, 6, 4, 6));

        eventsPanel = titled("Events", new JScrollPane(eventsView));
        eventsPanel.setPreferredSize(new Dimension(250, 230));

        JPanel column = new JPanel(new BorderLayout());
        column.add(titled("Program ( > is issued next)", new JScrollPane(programView)), BorderLayout.CENTER);
        column.add(eventsPanel, BorderLayout.SOUTH);
        column.setPreferredSize(new Dimension(250, 0));
        column.setBorder(new EmptyBorder(0, 6, 0, 0));
        return column;
    }

    private JComponent centerColumn()
    {
        // the store buffers have two more columns, so they get more of the width
        JPanel buffers = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        c.weightx = 0.42;
        buffers.add(titled("Load buffers", loadBuffers.view(4)), c);
        c.weightx = 0.58;
        buffers.add(titled("Store buffers", storeBuffers.view(4)), c);

        JPanel lower = new JPanel();
        lower.setLayout(new BoxLayout(lower, BoxLayout.Y_AXIS));
        lower.add(titled("Add/sub reservation stations", addStations.view(4)));
        lower.add(titled("Mul/div reservation stations", mulStations.view(4)));
        lower.add(buffers);

        // the timing table gets the height that is left, it is the one that grows with the program
        JPanel column = new JPanel(new BorderLayout());
        column.add(titled("Instruction timing (cycle numbers)", timing.view(8)), BorderLayout.CENTER);
        column.add(lower, BorderLayout.SOUTH);

        timing.widths(30, 150, 60, 50, 75, 70, 50, 150);
        addStations.widths(50, 45, 40, 80, 80, 45, 45, 70, 150);
        mulStations.widths(50, 45, 40, 80, 80, 45, 45, 70, 150);
        loadBuffers.widths(45, 40, 60, 65, 120);
        storeBuffers.widths(38, 40, 62, 58, 32, 70, 95);
        return column;
    }

    private JComponent rightColumn()
    {
        JPanel memory = titled("Memory (cells read or written)", memoryCells.view(6));
        JPanel column = new JPanel(new BorderLayout());
        column.add(titled("Register status", registerStatus.view(16)), BorderLayout.CENTER);
        column.add(memory, BorderLayout.SOUTH);
        column.setPreferredSize(new Dimension(310, 0));
        column.setBorder(new EmptyBorder(0, 0, 0, 6));
        registerStatus.widths(36, 36, 82, 36, 36, 82);
        return column;
    }

    private static JPanel titled(String title, JComponent content)
    {
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createTitledBorder(title));
        p.add(content, BorderLayout.CENTER);
        return p;
    }

    public static void main(String[] args) {
        if(args.length > 0)
            program = args[0];
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception e) {
                // the default look and feel works as well
            }
            start window = new start();
            window.setVisible(true);
            window.load(program);
        });
    }

    // Assembles a program and shows cycle 0. If the file cannot be used the
    // program that was loaded before is kept.
    public void load(String fileName)
    {
        try {
            new Hello(fileName);
            program = fileName;
            List<String> lines = Files.readAllLines(new File(fileName).toPath());
            programLines.clear();
            for (String line : lines)
                programLines.addElement(line.replace("\t", "    "));
            this.setTitle("Tomasulo simulator - " + new File(fileName).getName());
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), "Cannot load the program", JOptionPane.ERROR_MESSAGE);
            // Hello emptied the machine. Put the old program back if there was one.
            if (!programLines.isEmpty()) {
                try {
                    new Hello(program);
                } catch (IOException again) {
                    programLines.clear();
                }
            }
        }
        refresh(false);
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        Object source = e.getSource();
        try {
            if(source == stepButton)
            {
                Main.step();
                refresh(true);
            }
            else if(source == runButton)
            {
                // Refresh after every cycle, so that the yellow cells at
                // the end are the changes of the last cycle only.
                while (Main.step())
                    refresh(true);
            }
            else if(source == resetButton)
                load(program);
            else if(source == openButton)
                chooseProgram();
            else if(source == traceButton)
                new end();
        } catch (IllegalStateException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Simulation stopped", JOptionPane.ERROR_MESSAGE);
            refresh(true);
        }
    }

    private void chooseProgram()
    {
        File current = new File(program).getAbsoluteFile();
        JFileChooser chooser = new JFileChooser(current.getParentFile());
        chooser.setDialogTitle("Open program");
        chooser.setFileFilter(new FileNameExtensionFilter("Program files (*.txt)", "txt"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            load(chooser.getSelectedFile().getPath());
    }

    // Copies the state of Main into the window. With highlight the cells
    // that differ from the cycle before are coloured, without it (after a
    // load or reset) nothing is.
    void refresh(boolean highlight)
    {
        boolean loaded = Main.numOfInstructions > 0;
        int done = Main.cyclesDone();

        cycleLabel.setText("Cycle " + (loaded ? done : 0));
        if (!loaded)
            statusLabel.setText("No program loaded");
        else if (Main.finished)
            statusLabel.setText("Finished in " + done + " cycles");
        else if (done == 0)
            statusLabel.setText("Ready, press Step");
        else
            statusLabel.setText("Running");
        stepButton.setEnabled(loaded && !Main.finished);
        runButton.setEnabled(loaded && !Main.finished);
        resetButton.setEnabled(loaded);
        traceButton.setEnabled(loaded);

        nextLine = Main.pc < Main.numOfInstructions ? Main.table.get(Main.pc).line : 0;
        programView.repaint();
        if (nextLine > 0)
            programView.ensureIndexIsVisible(nextLine - 1);

        ((javax.swing.border.TitledBorder) eventsPanel.getBorder()).setTitle(done == 0 ? "Events" : "Events in cycle " + done);
        eventsPanel.repaint();
        StringBuilder events = new StringBuilder();
        if (done == 0 && loaded)
            events.append("Nothing has run yet.\nEach cycle does execute, write, issue in this order.");
        for (String event : Main.events)
            events.append(event).append("\n");
        if (Main.finished && loaded)
            events.append("\nAll instructions have written their results.");
        eventsView.setText(events.toString());
        eventsView.setCaretPosition(0);

        List<Object[]> rows = new ArrayList<>();
        for (Instruction i : Main.table)
            rows.add(new Object[] { i.id + 1, i.inst, i.name, cycle(i.issue), cycle(i.execStart), cycle(i.execEnd),
                    cycle(i.writeBack), state(i) });
        timing.show(rows, highlight);

        addStations.show(stationRows(Main.addInstructions), highlight);
        mulStations.show(stationRows(Main.mulInstructions), highlight);

        rows = new ArrayList<>();
        for (loadReservationObject s : Main.loadInstructions)
            rows.add(s.busy == 0 ? new Object[] { s.name, "", "", "", "" }
                    : new Object[] { s.name, "yes", s.address, s.remTime, s.myInstruction.inst });
        loadBuffers.show(rows, highlight);

        rows = new ArrayList<>();
        for (storeReservationObject s : Main.storeInstructions)
            rows.add(s.busy == 0 ? new Object[] { s.name, "", "", "", "", "", "" }
                    : new Object[] { s.name, "yes", s.address, s.q.isEmpty() ? s.v : "", s.q, s.remTime, s.myInstruction.inst });
        storeBuffers.show(rows, highlight);

        rows = new ArrayList<>();
        int half = Main.registers.length / 2;
        for (int r = 0; r < half; r++)
            rows.add(new Object[] { "F" + r, Main.registers[r], Main.registerValues[r],
                    "F" + (r + half), Main.registers[r + half], Main.registerValues[r + half] });
        registerStatus.show(rows, highlight);

        rows = new ArrayList<>();
        for (int address : Main.touchedMemory)
            rows.add(new Object[] { address, Main.data[address] });
        memoryCells.show(rows, highlight);

        configLabel.setText("Latency in cycles: add " + Main.addLatency + ", sub " + Main.subLatency + ", mul " + Main.mulLatency
                + ", div " + Main.divLatency + ", load " + Main.loadLatency + ", store " + Main.storeLatency
                + "      " + (new File(Hello.DEFAULT_CONFIG).isFile() ? "from " + Hello.DEFAULT_CONFIG : "defaults, no " + Hello.DEFAULT_CONFIG)
                + "      Yellow cells changed in the last cycle");
    }

    private static List<Object[]> stationRows(List<ReservationObject> stations)
    {
        List<Object[]> rows = new ArrayList<>();
        for (ReservationObject s : stations)
            rows.add(s.busy == 0 ? new Object[] { s.name, "", "", "", "", "", "", "", "" }
                    : new Object[] { s.name, "yes", s.op, s.Qj.isEmpty() ? s.vj : "", s.Qk.isEmpty() ? s.vk : "",
                            s.Qj, s.Qk, s.remTime, s.myInstruction.inst });
        return rows;
    }

    private static Object cycle(int c)
    {
        return c == 0 ? "" : (Object) c;
    }

    // Where the instruction is, in words. Derived from the timing table:
    // a cycle number of 0 means that step has not happened yet.
    private static String state(Instruction i)
    {
        if (i.issue == 0)
            return i.id == Main.pc && Main.cyclesDone() > 0 ? "waits for a free station" : "not issued";
        if (i.execStart == 0)
        {
            if (!operandsReady(i))
                return "waits for operands";
            // Same checks as Main.execute(): memory accesses to one address stay in program order.
            char kind = i.name.charAt(0);
            int address = Main.getBits(0, 20, i);
            if (kind == 'L' && Main.earlierStore(address, i.id))
                return "waits for a store";
            if (kind == 'S' && (Main.earlierStore(address, i.id) || Main.earlierLoad(address, i.id)))
                return "waits for memory order";
            // Issue and write come after execute in a cycle, so an instruction
            // that got its station or its last operand now starts in the next cycle.
            return "starts next cycle";
        }
        if (i.execEnd == 0)
            return "executing";
        if (i.writeBack == 0)
            return i.name.charAt(0) == 'S' ? "writes next cycle" : "waits for the bus";
        return "done";
    }

    private static boolean operandsReady(Instruction i)
    {
        for (ReservationObject s : Main.addInstructions)
            if (s.myInstruction == i)
                return s.Qj.isEmpty() && s.Qk.isEmpty();
        for (ReservationObject s : Main.mulInstructions)
            if (s.myInstruction == i)
                return s.Qj.isEmpty() && s.Qk.isEmpty();
        for (storeReservationObject s : Main.storeInstructions)
            if (s.myInstruction == i)
                return s.q.isEmpty();
        return true; // a load has no register operand
    }

    // A table that remembers the rows of the cycle before, so that the
    // renderer can colour the cells that changed.
    static class StateTable extends AbstractTableModel {

        final String[] columns;
        Object[][] rows = new Object[0][];
        Object[][] before = new Object[0][];
        JTable table;

        StateTable(String... columns)
        {
            this.columns = columns;
        }

        void show(List<Object[]> newRows, boolean highlight)
        {
            Object[][] next = newRows.toArray(new Object[0][]);
            before = highlight ? rows : next;
            rows = next;
            fireTableDataChanged();
        }

        boolean changed(int row, int column)
        {
            // a row that did not exist before (a new memory cell) counts as changed
            if (row >= before.length || before[row].length != rows[row].length)
                return true;
            return !String.valueOf(before[row][column]).equals(String.valueOf(rows[row][column]));
        }

        // The table in a scroll pane that is high enough for visibleRows rows.
        JScrollPane view(int visibleRows)
        {
            table = new JTable(this);
            table.setRowHeight(22);
            table.setRowSelectionAllowed(false);
            table.setFocusable(false);
            table.setFillsViewportHeight(true);
            table.setShowGrid(true);
            table.setGridColor(new Color(225, 225, 225));
            table.getTableHeader().setReorderingAllowed(false);
            table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
                @Override
                public Component getTableCellRendererComponent(JTable t, Object value, boolean sel, boolean focus, int row, int column) {
                    super.getTableCellRendererComponent(t, value, false, false, row, column);
                    setBackground(changed(row, column) ? CHANGED : t.getBackground());
                    setForeground(changed(row, column) ? Color.BLACK : t.getForeground());
                    setHorizontalAlignment(value instanceof Number ? RIGHT : LEFT);
                    setBorder(new EmptyBorder(0, 5, 0, 5));
                    return this;
                }
            });
            JScrollPane pane = new JScrollPane(table);
            int header = table.getTableHeader().getPreferredSize().height;
            pane.setPreferredSize(new Dimension(100, header + visibleRows * table.getRowHeight() + 4));
            return pane;
        }

        void widths(int... widths)
        {
            TableColumnModel model = table.getColumnModel();
            for (int i = 0; i < widths.length; i++)
                model.getColumn(i).setPreferredWidth(widths[i]);
        }

        @Override public int getRowCount() { return rows.length; }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }
        @Override public Object getValueAt(int row, int column) { return rows[row][column]; }
    }
}
