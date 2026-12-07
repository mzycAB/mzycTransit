package com.mzycab.mzyctransit.block;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import java.util.Arrays;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class CollisionShapes {
   private static final double SNAP = 0.03125;

   private CollisionShapes() {
   }

   public static VoxelShape of(double[][] pixelBoxes) {
      int count = pixelBoxes.length;
      if (count == 0) {
         return Shapes.empty();
      } else {
         double[][] boxes = new double[count][];
         int kept = 0;

         for (double[] box : pixelBoxes) {
            double x0 = snap(box[0] * 0.0625);
            double y0 = snap(box[1] * 0.0625);
            double z0 = snap(box[2] * 0.0625);
            double x1 = snap(box[3] * 0.0625);
            double y1 = snap(box[4] * 0.0625);
            double z1 = snap(box[5] * 0.0625);
            if (!(x1 <= x0) && !(y1 <= y0) && !(z1 <= z0)) {
               boxes[kept++] = new double[]{x0, y0, z0, x1, y1, z1};
            }
         }

         if (kept == 0) {
            return Shapes.empty();
         } else {
            if (kept != count) {
               boxes = Arrays.copyOf(boxes, kept);
            }

            double[] xs = planes(boxes, 0, 3);
            double[] ys = planes(boxes, 1, 4);
            double[] zs = planes(boxes, 2, 5);
            BitSetDiscreteVoxelShape discrete = new BitSetDiscreteVoxelShape(xs.length - 1, ys.length - 1, zs.length - 1);

            for (double[] boxx : boxes) {
               int x0 = Arrays.binarySearch(xs, boxx[0]);
               int x1 = Arrays.binarySearch(xs, boxx[3]);
               int y0 = Arrays.binarySearch(ys, boxx[1]);
               int y1 = Arrays.binarySearch(ys, boxx[4]);
               int z0 = Arrays.binarySearch(zs, boxx[2]);
               int z1 = Arrays.binarySearch(zs, boxx[5]);

               for (int x = x0; x < x1; x++) {
                  for (int y = y0; y < y1; y++) {
                     for (int z = z0; z < z1; z++) {
                        discrete.fill(x, y, z);
                     }
                  }
               }
            }

            return new CollisionShapes.RasterShape(discrete, xs, ys, zs).optimize();
         }
      }
   }

   private static double snap(double value) {
      return (double)Math.round(value / 0.03125) * 0.03125;
   }

   private static double[] planes(double[][] boxes, int low, int high) {
      double[] values = new double[boxes.length * 2];
      int n = 0;

      for (double[] box : boxes) {
         values[n++] = box[low];
         values[n++] = box[high];
      }

      Arrays.sort(values);
      int unique = 0;

      for (int i = 0; i < n; i++) {
         if (i == 0 || values[i] != values[unique - 1]) {
            values[unique++] = values[i];
         }
      }

      return Arrays.copyOf(values, unique);
   }

   private static final class RasterShape extends VoxelShape {
      private final DoubleList xs;
      private final DoubleList ys;
      private final DoubleList zs;

      RasterShape(DiscreteVoxelShape discrete, double[] xs, double[] ys, double[] zs) {
         super(discrete);
         this.xs = DoubleArrayList.wrap(xs);
         this.ys = DoubleArrayList.wrap(ys);
         this.zs = DoubleArrayList.wrap(zs);
      }

      public DoubleList getCoords(Axis axis) {
         return switch (axis) {
            case X -> this.xs;
            case Y -> this.ys;
            case Z -> this.zs;
            default -> throw new MatchException(null, null);
         };
      }
   }
}
