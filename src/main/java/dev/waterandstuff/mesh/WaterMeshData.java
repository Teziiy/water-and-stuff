package dev.waterandstuff.mesh;

import java.nio.ByteBuffer;
import org.jspecify.annotations.Nullable;

/** CPU-side result of meshing one 16x16x16 section. {@code faces} is a direct buffer of {@link WaterMesher#STRIDE}-byte face records. */
public record WaterMeshData(ByteBuffer faces, int faceCount, int sideCount, float @Nullable [] fallBases) {
}
