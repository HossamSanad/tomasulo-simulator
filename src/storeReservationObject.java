// A store buffer.
public class storeReservationObject {

    String name = "";
    int busy = 0;
    int address = 0;
    float v = 0;
    String q = "";      // station that will produce v, "" if v is ready
    int remTime = 0;

    Instruction myInstruction;

    public storeReservationObject(String name) {
        this.name = name;
    }

    public void clear()
    {
        busy = 0;
        address = 0;
        v = 0;
        q = "";
        remTime = 0;
        myInstruction = null;
    }

    public String toString()
    {
        if (busy == 0)
            return String.format("%-5s %d", name, busy);
        return String.format("%-5s %-4d %-7d %-10s %-4s %d", name, busy, address,
                q.isEmpty() ? v + "" : "-", q.isEmpty() ? "-" : q, remTime);
    }
}
