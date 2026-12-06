def inside_poly(poly, x, y):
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


def rect(x0, y0, x1, y1):
	return [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]


SIZE = 21

uturn = [
	rect(14.0, 3.0, 16.0, 21.0),          # 右侧直柄，一直到底
	rect(5.0, 3.0, 16.0, 5.0),            # 顶部横段
	rect(5.0, 4.0, 7.0, 11.0),            # 左竖段
	[(1.0, 10.0), (9.0, 10.0), (5.0, 16.0)],  # 朝下的箭头
]

straight = [
	rect(9.0, 2.0, 11.0, 4.0),   # 头顶 2px
	rect(3.0, 12.0, 18.0, 13.5),  # 底边
	# 两条斜边，用两条粗线近似
]


def line_poly(x0, y0, x1, y1, width):
	dx, dy = x1 - x0, y1 - y0
	length = (dx * dx + dy * dy) ** 0.5
	nx, ny = -dy / length * width / 2.0, dx / length * width / 2.0
	return [(x0 + nx, y0 + ny), (x1 + nx, y1 + ny), (x1 - nx, y1 - ny), (x0 - nx, y0 - ny)]


straight = [
	line_poly(10.0, 2.5, 4.0, 12.0, 1.8),
	line_poly(10.0, 2.5, 16.0, 12.0, 1.8),
	rect(3.0, 12.0, 18.0, 13.6),
]


def render(shapes, size=SIZE):
	grid = []
	for row in range(size):
		line = []
		for column in range(size):
			x, y = column + 0.5, row + 0.5
			mark = "."
			for shape in shapes:
				if inside_poly(shape, x, y):
					mark = "#"
					break
			line.append(mark)
		grid.append("".join(line))
	return grid


def mirror(rows):
	return [row[::-1] for row in rows]


for name, shapes in (("uturn", uturn), ("straight", straight)):
	print("--- " + name + " 21 ---")
	for row in render(shapes):
		print('\t\t\t"' + row + '",')

print("--- uturn 10 ---")


def shrink(rows, size):
	out = []
	for row in range(size):
		line = []
		for column in range(size):
			x = int(column * 21.0 / size)
			y = int(row * 21.0 / size)
			mark = "#" if rows[y][x] == "#" else "."
			line.append(mark)
		out.append("".join(line))
	return out


for row in shrink(render(uturn), 10):
	print('\t\t\t"' + row + '",')
print("--- straight 10 ---")
for row in shrink(render(straight), 10):
	print('\t\t\t"' + row + '",')
