// One row of the instruction timing table.
public class Instruction {

    int value = 0;      // the encoded instruction word
    String inst = "";   // the source line
    int id;             // position in the program
    int line = 0;       // line number in the program file, for the GUI

    String name = "";   // station or buffer the instruction was issued to

    // cycle numbers, 0 means it has not happened yet
    int issue = 0;
    int execStart = 0;
    int execEnd = 0;
    int writeBack = 0;

    float tempResult = 0;

    public Instruction(int value, String inst, int id)
    {
        this.value = value;
        this.inst = inst;
        this.id = id;
    }

    public String toString()
    {
        return inst + " " + issue + " " + execStart + " " + execEnd + " " + writeBack;
    }
}
