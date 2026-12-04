// An add/sub or mul/div reservation station.
public class ReservationObject {

    String name = "";
    int busy = 0;
    String op = "";

    float vj = 0;
    float vk = 0;
    String Qj = "";     // station that will produce vj, "" if vj is ready
    String Qk = "";

    int remTime = 0;    // execution cycles left

    Instruction myInstruction = null;

    public ReservationObject(String name)
    {
        this.name = name;
    }

    public void clear()
    {
        busy = 0;
        op = "";
        vj = 0;
        vk = 0;
        Qj = "";
        Qk = "";
        remTime = 0;
        myInstruction = null;
    }

    public String toString()
    {
        if (busy == 0)
            return String.format("%-5s %d", name, busy);
        return String.format("%-5s %-4d %-4s %-10s %-10s %-4s %-4s %d", name, busy, op,
                Qj.isEmpty() ? vj + "" : "-", Qk.isEmpty() ? vk + "" : "-",
                Qj.isEmpty() ? "-" : Qj, Qk.isEmpty() ? "-" : Qk, remTime);
    }
}
