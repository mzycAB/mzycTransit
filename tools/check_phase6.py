G, Y, B, PG = 200, 60, 20, 400


def cyc(pg):
    return G + Y + PG + B


def veh(pg, tt, t):
    if tt < 0 or t >= cyc(pg):
        return "GREEN"
    if t < G:
        d = (G - t + 19) // 20
        return f"G{d}"
    if t < G + Y:
        return "YELLOW"
    d = (cyc(pg) - t + 19) // 20
    return f"R{d}" if d <= 21 else "RED"


def ped(pg, tt, t):
    if tt < 0 or t >= cyc(pg):
        return "ped RED"
    rs = G + Y
    pe = rs + pg
    return f"ped GREEN({pe - t})" if rs <= t < pe else "ped RED"


for t in [0, 19, 20, 100, 140, 141, 199, 200, 259, 260, 261, 300, 659, 660, 679]:
    print(t, veh(PG, 0, t), ped(PG, 0, t))
print("cycle", cyc(PG))
