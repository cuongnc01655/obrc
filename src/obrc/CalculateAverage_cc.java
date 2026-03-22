package obrc;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.VarHandle;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.stream.Collectors;

import static java.nio.channels.FileChannel.MapMode.READ_ONLY;
import static java.nio.channels.FileChannel.MapMode.READ_WRITE;
import static java.nio.file.StandardOpenOption.*;

public class CalculateAverage_cc {
    static final String ID = "id";
    static final String TEMPERATURE = "temperature";
    static final String POINT = "point";
    static final long BASE = 0L;
    private static final MemoryLayout POINT_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName(ID),
            ValueLayout.JAVA_FLOAT.withName(TEMPERATURE)
    ).withName(POINT);

    // default varHandle return boxed object, so add withInvokeExactBehavior to avoid overhead
    static VarHandle POINT_ID_VH = POINT_LAYOUT.varHandle(
            MemoryLayout.PathElement.groupElement(ID)
    ).withInvokeExactBehavior();
    static VarHandle POINT_TEMP_VH = POINT_LAYOUT.varHandle(
            MemoryLayout.PathElement.groupElement(TEMPERATURE)
    ).withInvokeExactBehavior();

    static VarHandle POINT_ID_ARR_VH = POINT_LAYOUT.arrayElementVarHandle(
            MemoryLayout.PathElement.groupElement(ID)
    ).withInvokeExactBehavior();
    static VarHandle POINT_TEMP_ARR_VH = POINT_LAYOUT.arrayElementVarHandle(
            MemoryLayout.PathElement.groupElement(TEMPERATURE)
    ).withInvokeExactBehavior();
    private static final Random RANDOM = new Random();
    private static final Path PATH = Path.of("./measurements.bin");


    static void main() {
//        generateMeasurements();
        calculate();
    }

    private static void calculate() {
        var start = System.currentTimeMillis();
        try (var fileChannel = FileChannel.open(PATH, READ);
             var arena = Arena.ofShared()) {
            MemorySegment segment = fileChannel.map(READ_ONLY, BASE, fileChannel.size(), arena);
            var map = segment
                    .elements(POINT_LAYOUT).parallel()
                    .collect(Collectors.groupingBy(s -> (int) POINT_ID_VH.get(s, BASE),
                            Collectors.averagingDouble(s -> (float) POINT_TEMP_VH.get(s, BASE))));
            var duration = System.currentTimeMillis() - start;
            IO.println("Took " + duration + " ms");
            final float[] stationTemps = data();
            // verify result
            for (int i = 0; i < stationTemps.length; i++) {
                if (Math.abs(map.get(i) - stationTemps[i]) > 0.1f) {
                    IO.println("Error " + i + " Expected: " + stationTemps[i] + " Actual: " + map.get(i));
                }
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void generateMeasurements() {
        final float[] stations = data();
        System.out.println(Arrays.toString(stations));
        long recordsSize = 1_000_000_000L;
        try (var fileChannel = FileChannel.open(PATH, CREATE, WRITE, READ);
             var arena = Arena.ofConfined()
        ) {
            var offset = 0L;
            var size = recordsSize * POINT_LAYOUT.byteSize();
            var segment = fileChannel.map(READ_WRITE, offset, size, arena);
            for (var index = 0L; index < recordsSize; index++) {
                var id = RANDOM.nextInt(stations.length);
                var temp = (float) RANDOM.nextGaussian(stations[id], 10);
                POINT_ID_ARR_VH.set(segment, BASE, index, id);
                POINT_TEMP_ARR_VH.set(segment, BASE, index, temp);
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static float[] data() {
        final float[] stations = new float[500];
        for (var i = 0; i < stations.length; i++) {
            stations[i] = 20f + (i % 100) * 0.1f;
        }
        return stations;
    }
}
