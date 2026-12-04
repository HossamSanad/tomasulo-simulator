// A load buffer.
public class loadReservationObject {

    String name = "";
    int busy = 0;
    int address = 0;
    int remTime = 0;

    Instruction myInstruction;

    public loadReservationObject(String name)
    {
        this.name = name;
    }

    public void clear()
    {
        busy = 0;
        address = 0;
        remTime = 0;
        myInstruction = null;
    }

    public String toString()
    {
        if (busy == 0)
            return String.format("%-5s %d", name, busy);
        return String.format("%-5s %-4d %-7d %d", name, busy, address, remTime);
    }
}
