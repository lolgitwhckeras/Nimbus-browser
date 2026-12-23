#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Генератор превью интерфейса Nimbus для README (docs/screenshots/*.png).

Рисует стилизованные мокапы экранов в фирменной палитре Ui.java (тёмная тема):
BG #10131A, SURF #191D26, SURF2 #232937, TXT #E9ECF2, TXT2 #98A2B3, ACC #FA3E1E.
Это иллюстративные превью, а не снимки с устройства.

Запуск:  python3 generate.py   (нужен Pillow, шрифты DejaVu)
"""
import os
from PIL import Image, ImageDraw, ImageFont

S = 3                      # масштаб: 1dp = 3px (1080x2340, как скриншот с телефона)
W, H = 360 * S, 780 * S

BG    = (16, 19, 26)       # Ui.BG
SURF  = (25, 29, 38)       # Ui.SURF
SURF2 = (35, 41, 55)       # Ui.SURF2
SURF3 = (44, 51, 66)
BORDER= (44, 50, 63)
TXT   = (233, 236, 242)    # Ui.TXT
TXT2  = (152, 162, 179)    # Ui.TXT2
ACC   = (250, 62, 30)      # Ui.ACC
WHITE = (255, 255, 255)
OKL   = (61, 220, 132)

FDIR = '/usr/share/fonts/truetype/dejavu/'
def F(sz, bold=False):
    return ImageFont.truetype(FDIR + ('DejaVuSans-Bold.ttf' if bold else 'DejaVuSans.ttf'), sz)

def rr(d, x0, y0, x1, y1, r, fill=None, outline=None, width=1):
    d.rounded_rectangle([x0, y0, x1, y1], radius=r, fill=fill,
                        outline=outline, width=width)

def center_text(d, cx, y, s, f, fill):
    d.text((cx - d.textlength(s, font=f) / 2, y), s, font=f, fill=fill)

# ---------------------------------------------------------------- иконки ----
def ic_back(d, cx, cy, r, c, w):
    d.line([(cx + r * .45, cy - r), (cx - r * .45, cy), (cx + r * .45, cy + r)],
           fill=c, width=w, joint='curve')

def ic_fwd(d, cx, cy, r, c, w):
    d.line([(cx - r * .45, cy - r), (cx + r * .45, cy), (cx - r * .45, cy + r)],
           fill=c, width=w, joint='curve')

def ic_reload(d, cx, cy, r, c, w):
    d.arc([cx - r, cy - r, cx + r, cy + r], start=-60, end=150, fill=c, width=w)
    ax, ay = cx + r * .62, cy - r * .72
    d.polygon([(ax - r * .34, ay - r * .18), (ax + r * .38, ay - r * .05),
               (ax - r * .05, ay + r * .40)], fill=c)

def ic_home(d, cx, cy, r, c, w):
    d.polygon([(cx - r, cy - r * .05), (cx, cy - r * .95), (cx + r, cy - r * .05)], outline=c, width=w)
    d.line([(cx - r * .72, cy - r * .2), (cx - r * .72, cy + r), (cx + r * .72, cy + r),
            (cx + r * .72, cy - r * .2)], fill=c, width=w, joint='curve')

def ic_download(d, cx, cy, r, c, w):
    d.line([(cx, cy - r), (cx, cy + r * .45)], fill=c, width=w, joint='curve')
    d.line([(cx - r * .5, cy - r * .1), (cx, cy + r * .5), (cx + r * .5, cy - r * .1)],
           fill=c, width=w, joint='curve')
    d.line([(cx - r, cy + r), (cx + r, cy + r)], fill=c, width=w, joint='curve')

def ic_pip(d, cx, cy, r, c, w):
    rr(d, cx - r, cy - r * .78, cx + r, cy + r * .78, r * .22, outline=c, width=w)
    rr(d, cx + r * .02, cy - r * .04, cx + r * .62, cy + r * .5, r * .10, fill=c)

def ic_menu(d, cx, cy, r, c, w):
    for i in (-1, 0, 1):
        d.ellipse([cx - w * .55, cy + i * r * .62 - w * .55,
                   cx + w * .55, cy + i * r * .62 + w * .55], fill=c)

def ic_search(d, cx, cy, r, c, w):
    d.ellipse([cx - r, cy - r, cx + r * .45, cy + r * .45], outline=c, width=w)
    d.line([(cx + r * .32, cy + r * .32), (cx + r, cy + r)], fill=c, width=w, joint='curve')

def ic_plus(d, cx, cy, r, c, w):
    d.line([(cx - r, cy), (cx + r, cy)], fill=c, width=w, joint='curve')
    d.line([(cx, cy - r), (cx, cy + r)], fill=c, width=w, joint='curve')

def ic_bookmark(d, cx, cy, r, c, w, plus=False):
    d.line([(cx - r * .6, cy - r), (cx + r * .6, cy - r), (cx + r * .6, cy + r),
            (cx, cy + r * .45), (cx - r * .6, cy + r), (cx - r * .6, cy - r)],
           fill=c, width=w, joint='curve')
    if plus:
        d.line([(cx - r * .22, cy - r * .55), (cx + r * .22, cy - r * .55)],
               fill=c, width=max(2, w - 2), joint='curve')

def ic_clock(d, cx, cy, r, c, w):
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=c, width=w)
    d.line([(cx, cy - r * .5), (cx, cy), (cx + r * .45, cy + r * .25)],
           fill=c, width=max(2, w - 1), joint='curve')

def ic_gear(d, cx, cy, r, c, w):
    for i in range(8):
        a = i * 45 * 3.14159 / 180
        d.line([(cx + __import__('math').cos(a) * r * .62, cy + __import__('math').sin(a) * r * .62),
                (cx + __import__('math').cos(a) * r, cy + __import__('math').sin(a) * r)],
               fill=c, width=w + 2, joint='curve')
    d.ellipse([cx - r * .62, cy - r * .62, cx + r * .62, cy + r * .62], outline=c, width=w)
    d.ellipse([cx - r * .22, cy - r * .22, cx + r * .22, cy + r * .22], outline=c, width=max(2, w - 1))

def ic_ext(d, cx, cy, r, c, w):
    rr(d, cx - r, cy - r, cx - r * .05, cy - r * .05, r * .25, outline=c, width=w)
    rr(d, cx + r * .05, cy - r, cx + r, cy - r * .05, r * .25, fill=c)
    rr(d, cx - r, cy + r * .05, cx - r * .05, cy + r, r * .25, fill=c)
    rr(d, cx + r * .05, cy + r * .05, cx + r, cy + r, r * .25, outline=c, width=w)

def ic_monitor(d, cx, cy, r, c, w):
    rr(d, cx - r, cy - r * .8, cx + r, cy + r * .55, r * .18, outline=c, width=w)
    d.line([(cx, cy + r * .55), (cx, cy + r)], fill=c, width=w, joint='curve')
    d.line([(cx - r * .5, cy + r), (cx + r * .5, cy + r)], fill=c, width=w, joint='curve')

def ic_tabs(d, cx, cy, r, c, w):
    rr(d, cx - r, cy - r, cx + r * .55, cy + r * .55, r * .25, outline=c, width=w)
    d.line([(cx - r * .6, cy - r * .72), (cx + r * .85, cy - r * .72)], fill=c, width=w - 2, joint='curve')
    d.line([(cx - r * .6, cy - r * .95), (cx + r * .55, cy - r * .95)], fill=c, width=w - 2, joint='curve')

def ic_music(d, cx, cy, r, c):
    d.line([(cx + r * .1, cy - r), (cx + r * .1, cy + r * .45)], fill=c, width=8, joint='curve')
    d.polygon([(cx + r * .1, cy - r), (cx + r, cy - r * .7), (cx + r, cy - r * .35),
               (cx + r * .1, cy - r * .62)], fill=c)
    d.ellipse([cx - r * .55, cy + r * .22, cx + r * .28, cy + r], fill=c)

def ic_doc(d, cx, cy, r, c):
    rr(d, cx - r * .55, cy - r, cx + r * .55, cy + r, r * .18, outline=c, width=7)
    for i in range(3):
        y = cy - r * .35 + i * r * .45
        d.line([(cx - r * .3, y), (cx + r * .3, y)], fill=c, width=6)

def ic_film(d, cx, cy, r, c):
    rr(d, cx - r, cy - r * .72, cx + r, cy + r * .72, r * .18, outline=c, width=7)
    d.line([(cx, cy - r * .72), (cx, cy + r * .72)], fill=c, width=6)
    for i in (-1, 1):
        for j in (-1, 0, 1):
            d.ellipse([cx + i * r * .72 - 5, cy + j * r * .42 - 5,
                       cx + i * r * .72 + 5, cy + j * r * .42 + 5], fill=c)

# --------------------------------------------------------------- каркас -----
def statusbar(d):
    d.text((54, 42), '23:47', font=F(44, True), fill=TXT)
    # wifi: веер дуг вокруг центра, без наезда на батарею
    cx, cy = W - 374, 92
    for r_ in (22, 40, 58):
        d.arc([cx - r_, cy - r_, cx + r_, cy + r_], start=205, end=335,
              fill=TXT, width=9)
    d.ellipse([cx - 8, cy - 8, cx + 8, cy + 8], fill=TXT)
    # батарея
    rr(d, W - 300, 40, W - 140, 100, 16, outline=TXT, width=8)
    d.line([(W - 132, 58), (W - 132, 82)], fill=TXT, width=8, joint='curve')
    rr(d, W - 292, 48, W - 200, 92, 9, fill=OKL)

def topbar(d, y=114, h=150):
    d.rectangle([0, y, W, y + h], fill=BG)
    # чип вкладок
    rr(d, 36, y + 30, 132, y + 120, 27, fill=SURF2)
    center_text(d, 84, y + 47, '3', F(46, True), TXT)
    # строка адреса
    rr(d, 162, y + 24, W - 150, y + 126, 51, fill=SURF2)
    ic_search(d, 222, y + 75, 22, TXT2, 8)
    d.text((276, y + 52), 'nimbus://newtab', font=F(42), fill=TXT2)
    ic_menu(d, W - 90, y + 75, 26, TXT, 12)
    return y + h

def bottombar(d, y):
    d.rectangle([0, y, W, H], fill=SURF)
    xs = [W * k / 7 for k in range(1, 7)]
    r, wd = 34, 10
    ic_back(d, xs[0], y + 84, r, TXT2, wd)
    ic_fwd(d, xs[1], y + 84, r, TXT2, wd)
    ic_reload(d, xs[2], y + 84, r - 4, TXT2, wd)
    ic_home(d, xs[3], y + 84, r, TXT2, wd)
    ic_download(d, xs[4], y + 84, r, TXT2, wd)
    ic_pip(d, xs[5], y + 84, r, TXT2, wd)

TILES = [('Я', (252, 63, 29), 'Яндекс'), ('Y', (255, 0, 51), 'YouTube'),
         ('G', (137, 87, 229), 'GitHub'),  ('W', (224, 228, 234), 'Википедия'),
         ('T', (42, 171, 238), 'Telegram'), ('M', (234, 67, 53), 'Gmail')]

def newtab_page(d, y0):
    d.rectangle([0, y0, W, H - 168 * 1], fill=BG)
    x0, x1 = 72, W - 72
    d.text((x0, y0 + 66), 'Новая вкладка', font=F(88, True), fill=TXT)
    y = y0 + 240
    # поисковая строка + кнопка
    rr(d, x0, y, x1 - 288, y + 156, 78, fill=SURF, outline=BORDER, width=3)
    d.text((x0 + 60, y + 52), 'Поиск или адрес', font=F(51), fill=TXT2)
    rr(d, x1 - 264, y, x1, y + 156, 78, fill=ACC)
    center_text(d, x1 - 132, y + 52, 'Найти', F(51, True), WHITE)
    # плитки
    y += 264
    tw, th, gap = (x1 - x0 - 2 * 42) // 3, 300, 42
    for i, (ch, col, name) in enumerate(TILES):
        cx0 = x0 + (i % 3) * (tw + gap)
        cy0 = y + (i // 3) * (th + 42)
        rr(d, cx0, cy0, cx0 + tw, cy0 + th, 54, fill=SURF)
        m0x, m0y = cx0 + (tw - 138) / 2, cy0 + 40
        rr(d, m0x, m0y, m0x + 138, m0y + 138, 42, fill=col)
        center_text(d, m0x + 69, m0y + 38, ch, F(60, True), BG)
        d.text((cx0 + (tw - d.textlength(name, font=F(36))) / 2, cy0 + 210),
               name, font=F(36), fill=TXT2)
    y += 2 * (th + 42) + 48
    d.text((x0, y), 'Долгое нажатие на плитку — убрать её.', font=F(33), fill=TXT2)
    d.text((x0, y + 54), 'Новые плитки — в меню («Добавить плитку»).',
           font=F(33), fill=TXT2)

def screen_home():
    img = Image.new('RGB', (W, H), BG)
    d = ImageDraw.Draw(img)
    statusbar(d)
    y = topbar(d)
    newtab_page(d, y)
    bottombar(d, H - 168)
    return img

MENU = [('ic_plus', 'Новая вкладка'), ('ic_tabs', 'Все вкладки'), ('ic_home', 'Домой'),
        ('ic_pip', 'Мини-плеер видео'), ('ic_bookmark', 'Закладки'), ('ic_clock', 'История'),
        ('ic_bookmark_p', 'Добавить в закладки'), ('ic_download', 'Загрузки'),
        ('ic_ext', 'Расширения'), ('ic_gear', 'Настройки'), ('ic_monitor', 'Версия для ПК: выкл')]

def screen_menu():
    img = screen_home()
    ov = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    od.rectangle([0, 264, W, H], fill=(0, 0, 0, 150))
    img = Image.alpha_composite(img.convert('RGBA'), ov).convert('RGB')
    d = ImageDraw.Draw(img)
    # панель растёт из «⋮»
    x1 = W - 30
    x0 = x1 - 930
    y0 = 300
    rowh = 138
    y1 = y0 + 24 + len(MENU) * rowh + 12
    d.rounded_rectangle([x0 + 6, y0 + 14, x1 + 6, y1 + 14], radius=54, fill=(0, 0, 0))
    rr(d, x0, y0, x1, y1, 54, fill=SURF3)
    ICONS = {'ic_plus': ic_plus, 'ic_tabs': ic_tabs, 'ic_home': ic_home, 'ic_pip': ic_pip,
             'ic_bookmark': ic_bookmark, 'ic_clock': ic_clock, 'ic_download': ic_download,
             'ic_ext': ic_ext, 'ic_gear': ic_gear, 'ic_monitor': ic_monitor}
    for i, (ic, label) in enumerate(MENU):
        ry = y0 + 24 + i * rowh
        fx, fy = x0 + 78, ry + rowh // 2
        if ic == 'ic_bookmark_p':
            ic_bookmark(d, fx, fy, 30, TXT2, 8, plus=True)
        else:
            ICONS[ic](d, fx, fy, 30, TXT2, 8)
        d.text((x0 + 150, ry + rowh // 2 - 26), label, font=F(48), fill=TXT)
        if i < len(MENU) - 1:
            d.line([(x0 + 42, ry + rowh), (x1 - 42, ry + rowh)], fill=(56, 63, 78), width=2)
    return img

ROWS_TODAY = [('film', (149, 91, 255), 'matrix-trailer-4k.mp4', '842 МБ • video-pokaz.rf'),
              ('doc',  OKL, 'NimbusBrowser-3.6.4.apk', '1.6 МБ • github.com'),
              ('music', (255, 158, 44), 'sunrise-remix.mp3', '9.7 МБ • music.example.net'),
              ('dl',   (66, 133, 244), 'archive-e2e.zip', '46% • 2,4 из 5,2 МБ')]
ROWS_YDAY = [('doc', (234, 67, 53), 'notes-scan.pdf', '3,1 МБ • cloud.mail.ru')]

def screen_downloads():
    img = Image.new('RGB', (W, H), BG)
    d = ImageDraw.Draw(img)
    statusbar(d)
    d.rectangle([0, 114, W, 264], fill=BG)
    ic_back(d, 90, 189, 26, TXT, 11)
    d.text((168, 158), 'Загрузки', font=F(64, True), fill=TXT)
    ic_search(d, W - 108, 189, 26, TXT2, 9)
    # поиск
    rr(d, 36, 296, W - 36, 428, 66, fill=SURF, outline=BORDER, width=3)
    d.text((108, 340), 'Поиск по имени', font=F(46), fill=TXT2)
    # фильтры
    chips = [('Все', True), ('Аудио', False), ('Документы', False), ('Прочее', False)]
    cx = 36
    for label, act in chips:
        f = F(44, act)
        wch = int(d.textlength(label, font=f)) + 108
        rr(d, cx, 470, cx + wch, 566, 48, fill=ACC if act else SURF2)
        center_text(d, cx + wch / 2, 496, label, f, WHITE if act else TXT2)
        cx += wch + 24
    y = 640
    for title, rows in (('СЕГОДНЯ, 23 ДЕКАБРЯ', ROWS_TODAY), ('ВЧЕРА, 22 ДЕКАБРЯ', ROWS_YDAY)):
        d.text((48, y), title, font=F(38, True), fill=TXT2)
        y += 84
        for kind, col, name, sub in rows:
            h = 264 if kind == 'dl' else 216
            rr(d, 36, y, W - 36, y + h, 54, fill=SURF)
            tx0, ty0 = 66, y + (h - 156) // 2
            rr(d, tx0, ty0, tx0 + 156, ty0 + 156, 42, fill=col)
            if kind == 'film':
                ic_film(d, tx0 + 78, ty0 + 78, 52, BG)
            elif kind == 'music':
                ic_music(d, tx0 + 78, ty0 + 78, 52, BG)
            else:
                ic_doc(d, tx0 + 78, ty0 + 78, 54, BG)
            nx = tx0 + 156 + 48
            d.text((nx, y + (46 if kind == 'dl' else 58)), name, font=F(48 if kind != 'dl' else 46), fill=TXT)
            d.text((nx, y + (118 if kind != 'dl' else 112)), sub, font=F(38), fill=TXT2)
            if kind == 'dl':
                pbx1 = W - 220
                rr(d, nx, y + 182, pbx1, y + 206, 12, fill=SURF2)
                rr(d, nx, y + 182, nx + (pbx1 - nx) * .46, y + 206, 12, fill=ACC)
                for bx in (W - 196, W - 172):   # пауза: две палочки
                    rr(d, bx, y + 174, bx + 12, y + 214, 6, fill=ACC)
            else:
                for i in (-1, 0, 1):
                    d.ellipse([W - 96 - 6, y + h // 2 + i * 30 - 6, W - 96 + 6, y + h // 2 + i * 30 + 6],
                              fill=TXT2)
            y += h + 30
        y += 36
    return img

def main():
    out = os.path.dirname(os.path.abspath(__file__))
    screen_home().save(os.path.join(out, 'home.png'), optimize=True)
    screen_menu().save(os.path.join(out, 'menu.png'), optimize=True)
    screen_downloads().save(os.path.join(out, 'downloads.png'), optimize=True)
    print('OK: home.png, menu.png, downloads.png')

if __name__ == '__main__':
    main()
