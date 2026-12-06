import math

SHAPES = {
	"left": [
		[(0.0, 4.5), (4.6, 0.6), (4.6, 8.4)],
		[(3.4, 3.4), (9.0, 3.4), (9.0, 5.6), (3.4, 5.6)],
	],
	"straight": [
		[(4.5, 0.0), (8.4, 4.6), (0.6, 4.6)],
		[(3.4, 3.4), (5.6, 3.4), (5.6, 9.0), (3.4, 9.0)],
	],
	"uturn": [
		[(5.8, 1.4), (7.9, 1.4), (7.9, 9.0), (5.8, 9.0)],
		[(1.4, 1.4), (7.9, 1.4), (7.9, 3.3), (1.4, 3.3)],
		[(1.6, 1.4), (3.5, 1.4), (3.5, 5.6), (1.6, 5.6)],
		[(0.4, 5.0), (4.8, 5.0), (2.6, 8.8)],
	],
}


def inside(poly, x, y):
	result = False
	n = len(poly)
	for i in range(n):
		x0, y0 = poly[i]
		x1, y1 = poly[(i + 1) % n]
		if (y0 > y) != (y1 > y):
			xin = (x1 - x0) * (y - y0) / (y1 - y0) + x0
			if x < xin:
				result = not result
	return result


def raster(name, size):
	scale = size / 9.0
	grid = []
	for row in range(size):
		line = []
		for column in range(size):
			x = (column + 0.5) / scale
			y = (row + 0.5) / scale
			mark = "."
			for poly in SHAPES[name]:
				if inside([(px * 1.0, py * 1.0) for px, py in poly], x, y):
					mark = "#"
					break
			line.append(mark)
		grid.append("".join(line))
	return grid


def mirror(rows):
	return [row[::-1] for row in rows]


for name in ("left", "straight", "uturn"):
	for size in (9, 13):
		print("--- %s %dx%d ---" % (name, size, size))
		for row in raster(name, size):
			print('\t\t\t"' + row + '",')
print("--- right 9 ---")
for row in mirror(raster("left", 9)):
	print('\t\t\t"' + row + '",')
print("--- right 13 ---")
for row in mirror(raster("left", 13)):
	print('\t\t\t"' + row + '",')
