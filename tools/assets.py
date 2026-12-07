from pathlib import Path
from PIL import Image
import json
base=Path('src/main/resources/assets/flint')
notes={
 'creeper': (
 ['Крипер. Стой, он впереди.', 'Вижу крипера. Держимся подальше.', 'Тихо. Этот зелёный не дружелюбный.', 'Крипер рядом. Не спеши.'],
 ['Creeper ahead. Hold up.', 'I see a creeper. Let’s give it room.', 'Easy. That green one isn’t friendly.', 'Creeper nearby. No rush.']),
 'threat': (
 ['Там кто-то недружелюбный.', 'Постой. Я вижу враждебного моба.', 'Смотри туда. Мы тут не одни.', 'Впереди опасно. Давай осторожно.'],
 ['Something unfriendly over there.', 'Wait. I see a hostile mob.', 'Look there. We’re not alone.', 'Something dangerous ahead. Easy now.']),
 'ore': (
 ['Вижу руду. Прямо там, куда ты смотришь.', 'Подожди. Это не обычный камень.', 'Видишь, как она блестит?', 'О, руда! Смотри сюда.'],
 ['I see ore, right where you’re looking.', 'Wait. That’s not ordinary stone.', 'See how that block shines?', 'Oh, ore! Look here.']),
 'animal': (
 ['О, корова. У неё сегодня свои дела.', 'Может, она покажет нам дорогу? М-м, вряд ли.', 'Привет, корова! Нет, это не тебе.', 'Корова. Оставим её в покое.'],
 ['A cow. It looks busy.', 'Think it knows the way? Probably not.', 'Hello, cow! No, not you.', 'A cow. Let’s leave it be.']),
 'villager': (
 ['Житель! Может, здесь неподалёку деревня.', 'Смотри, местный. Интересно, куда идёт?', 'Хм-м. Кажется, я уже говорю как он.', 'О, сосед. Здороваться не будем мешать.'],
 ['A villager! Maybe there’s a village nearby.', 'A local. I wonder where they’re going.', 'Hmm. I think I sound like them already.', 'Hello, neighbor. Let’s give them room.']),
 'dark': (
 ['Темно. Держимся рядом, ладно?', 'Не вижу далеко. Тут бы факел.', 'В такой темноте я лучше рядом с тобой.', 'Слушай, давай здесь не спешить.'],
 ['It’s dark. Stick together, okay?', 'I can’t see far. A torch would help.', 'I’d rather stay close to you in this dark.', 'Hey, let’s take it slow here.']),
 'rain': (
 ['Дождь. Уши потом долго сохнут.', 'Дождь начался. Я всё равно с тобой.', 'Ух. Хочу к тёплой печке.', 'Капли на усах. Очень неудобно.'],
 ['Rain. My ears take ages to dry.', 'It’s raining. I’m still with you.', 'Brr. A warm furnace sounds good.', 'Drops in my whiskers. Not a fan.'])
}
for i,locale in enumerate(('ru_ru','en_us')):
 p=base/'lang'/(locale+'.json');data=json.loads(p.read_text())
 for scene,lines in notes.items():
  for j,line in enumerate(lines[i]):
   data[f'flint.scene.{scene}.{j}']=('Флинт: ' if not i else 'Flint: ')+line
 p.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n')
d=base/'textures/entity'
skin=Image.open(d/'flint.png').convert('RGBA')
bounds=[(8,12,11,15),(13,12,16,15)]
hats=[(40,12,43,15),(45,12,48,15)]
for cue in ('alert','curious','happy','uneasy'):
 im=skin.copy()
 for side,(face,hat) in enumerate(zip(bounds,hats)):
  eye=skin.crop(face);eye.alpha_composite(skin.crop(hat))
  # Original 3x3 silhouettes, with small changes to the whites/pupil placement.
  if cue=='alert':eye.putpixel((1,0),(198,198,198,255));eye.putpixel((1,1),(24,24,24,255))
  if cue=='curious':eye.putpixel((2 if side==0 else 0,0),(8,8,8,255));eye.putpixel((1,0),(232,232,232,255))
  if cue=='happy':eye.putpixel((2 if side==0 else 0,0),(0,0,0,255));eye.putpixel((1,1),(222,222,222,255))
  if cue=='uneasy':eye.putpixel((2 if side==0 else 0,0),(93,93,93,255));eye.putpixel((2 if side==0 else 0,1),(137,137,137,255))
  im.paste(eye,(face[0],face[1]));im.paste((0,0,0,0),hat)
 im.save(d/f'flint_{cue}.png')
 diff={(x,y) for y in range(64) for x in range(64) if im.getpixel((x,y))!=skin.getpixel((x,y))}
 assert diff and all(any(a<=x<c and b<=y<e for a,b,c,e in bounds+hats) for x,y in diff)
print('PASS: 28 lines in each language, 4 textures with eye-only differences.')
