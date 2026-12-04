# Project report (January 2023)

Transcribed from the report handed in with the project in January 2023, with spelling and wording corrected. The original screenshots of the output window are replaced by the timing tables they showed. Notes in italics are from 2026 and say where the simulator works differently now.

## Code structure

Classes:

1. `Hello`
2. `Instruction`
3. `ReservationObject`
4. `loadReservationObject`
5. `storeReservationObject`
6. `Main`
7. `MyFrame`

GUI classes:

8. `start`
9. `end`

*What each class does is listed under Layout in the [README](../README.md#layout).*

## Approach

The `start` class opens a window with one button that starts the execution. On a click the window closes and the constructor of `Hello` is called. The constructor calls `readData`, which converts the assembly instructions into machine code, and then calls `Main.start`.

`Main.start` runs the clock. In every cycle it makes three calls, in this order:

1. execute
2. write
3. fetch

**Execute.** For each instruction in a reservation station, check whether its operands are ready. If they are, start the execution, or continue it if it has already started. When the remaining time reaches zero, remove the instruction from the reservation station and put it in the write-back queue.

**Write.** Results are written first in, first out: the first instruction that left its reservation station, which is the first one that finished executing, writes first. If two instructions finish in the same cycle, one of them is chosen at random.

**Fetch.** Create the instruction and check whether its operands are ready. An operand that is ready is copied into `Vj` or `Vk`. An operand that an earlier instruction is still going to produce is recorded as the name of that instruction's station, in `Qj` or `Qk`.

*2026: the three steps are the same and in the same order; "fetch" is called "issue" now. A station stays busy until its result is written, and a tie between two instructions that finish in the same cycle goes to the one earlier in the program. The window with one button was replaced by the stepping window shown in the README. See [CHANGELOG.md](../CHANGELOG.md).*

## Test cases

In all three tests `F6 = F2 = 50.5`.

*2026: memory address 100 holds 50.5 and every latency is 4 cycles. The report showed each run as screenshots of the output window, one block per cycle. For each instruction a block listed the cycle it was issued in, the cycles it executed in, and the cycle it wrote in with the result (`r`). The last table of test 1, as the window printed it:*

```
current clock:12
table:
L.D F6 100  ||  1  ||  2,3,4,5,  ||  6.. r:50.5
L.D F2 100  ||  2  ||  3,4,5,6,  ||  7.. r:50.5
ADD.D F9 F2 F6  ||  3  ||  8,9,10,11,  ||  12.. r:101.0
```

### Test 1: add

```
L.D F6 100
L.D F2 100
ADD.D F9 F2 F6
```

| Instruction | Issue | Execute | Write | Result |
| --- | --- | --- | --- | --- |
| `L.D F6 100` | 1 | 2 to 5 | 6 | 50.5 |
| `L.D F2 100` | 2 | 3 to 6 | 7 | 50.5 |
| `ADD.D F9 F2 F6` | 3 | 8 to 11 | 12 | 101.0 |

### Test 2: multiply

```
L.D F6 100
L.D F2 100
MUL.D F9 F2 F6
```

| Instruction | Issue | Execute | Write | Result |
| --- | --- | --- | --- | --- |
| `L.D F6 100` | 1 | 2 to 5 | 6 | 50.5 |
| `L.D F2 100` | 2 | 3 to 6 | 7 | 50.5 |
| `MUL.D F9 F2 F6` | 3 | 8 to 11 | 12 | 2550.25 |

### Test 3: divide

```
L.D F6 100
L.D F2 100
DIV.D F9 F2 F6
```

| Instruction | Issue | Execute | Write | Result |
| --- | --- | --- | --- | --- |
| `L.D F6 100` | 1 | 2 to 5 | 6 | 50.5 |
| `L.D F2 100` | 2 | 3 to 6 | 7 | 50.5 |
| `DIV.D F9 F2 F6` | 3 | 8 to 11 | 12 | 1.0 |

*2026: in all three the operation waits for the second load, which is on the bus in cycle 7, and starts in cycle 8. The simulator still gives these timings and results. `reportTestCases()` in `test/TomasuloTest.java` checks them.*
