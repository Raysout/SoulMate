# Расширение SoulMate и создание аддонов (`EXTENDING.md`)

> Архитектура SoulMate построена по принципу **Open/Closed** и **Registry-First**: новые приказы, ветки Behavior Tree, сенсоры, профили пола, голосовые паки и слои модели добавляются без правок в `CompanionEntity`, рендерере или UI.

---

## 1. Как добавить новый приказ (Order) за 5 минут

Любое действие, зарегистрированное в `CompanionTaskRegistry`, **автоматически**:
1. появляется в UI меню приказов (`CompanionMenuScreen`) с полями ввода параметров;
2. выполняется в ветке `ActiveTaskBranchNode` (приоритет `300`) через своё BT-поддерево;
3. экспортируется в схему инструментов (Tool Schema) для ИИ-чата;
4. проверяется по дереву навыков (`requiredSkills`).

### Шаг 1. Создай изолированный класс в `feature/tasks/` (или в своём аддоне)
```java
package com.example.myaddon;

import com.soulmate.ai.bt.composite.SequenceNode;
import com.soulmate.ai.bt.leaf.CollectDropsNode;
import com.soulmate.ai.bt.leaf.DepositOrOfferItemsNode;
import com.soulmate.ai.bt.leaf.ReturnToOwnerNode;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.task.CompanionTaskDefinition;
import com.soulmate.api.task.TaskInstance;
import com.soulmate.api.task.TaskParamSpec;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Set;

public final class GatherLootTask {
	public static final Identifier ID = Identifier.fromNamespaceAndPath("myaddon", "gather_loot");

	public static CompanionTaskDefinition definition() {
		return new CompanionTaskDefinition(
				ID,
				"Gather Loot",
				"Pick up nearby dropped items and bring them back to the owner.",
				List.of(TaskParamSpec.integer("radius", 8, 2, 24, "Pickup radius in blocks")),
				Set.of(),
				GatherLootTask::buildSubtree);
	}

	private static BtNode buildSubtree(TaskInstance task) {
		int radius = task.intParam("radius", 8, 2, 24);
		return new SequenceNode(List.of(
				new CollectDropsNode(radius, "", 1.15, 100L),
				new ReturnToOwnerNode(2.4, 1.15, 120L),
				new DepositOrOfferItemsNode(8, "Collected nearby items")
		));
	}
}
```

### Шаг 2. Зарегистрируй приказ через `SoulMateRegistries`
- Внутри SoulMate — добавь одну строку `registries.registerTask(GatherLootTask.definition());` в `SoulMateCoreAddon.java`.
- В стороннем аддоне — зарегистрируй через entrypoint `"soulmate_addon"` (см. раздел 3 ниже).

Никаких правок в `CompanionEntity`, `CompanionMenuScreen` или `switch/if-else` не требуется!

---

## 2. Как добавить новый сценарий «Попросить» (`CompanionRequestHandler`) за 5 минут

В отличие от жёстких приказов (`Orders`), сценарии **«Попросить»** (`Requests`) оценивают текущий контекст Друга и могут:
- мгновенно выполнить просьбу (`RequestResult.fulfilled(...)`);
- вежливо отказать с подсказкой (`RequestResult.declined(...)` / `declinedWithSuggestion(...)`);
- запустить срочное BT-поддерево в ветке `ActiveRequest` с приоритетом `200` (`RequestResult.asyncSubtree(...)`), прерывающее нижние приказы с вызовом `onStop()`;
- поставить обычный приказ в очередь (`ctx.companion().enqueueOrder(...)` — мост `Request -> TaskQueue`).

Любой обработчик в `RequestHandlerRegistry` **автоматически** появляется на вкладке **Ask** в `CompanionMenuScreen`, в команде `/companion ask` и в схеме инструментов для ИИ.

### Шаг 1. Создай класс, реализующий `CompanionRequestHandler`
```java
package com.example.myaddon;

import com.soulmate.api.appearance.VoiceEvent;
import com.soulmate.api.request.CompanionRequestHandler;
import com.soulmate.api.request.RequestContext;
import com.soulmate.api.request.RequestResult;
import com.soulmate.api.task.TaskParamSpec;
import net.minecraft.resources.Identifier;

import java.util.List;

public final class AskStatusRequest implements CompanionRequestHandler {
	public static final Identifier ID = Identifier.fromNamespaceAndPath("myaddon", "ask_status");

	@Override public Identifier id() { return ID; }
	@Override public String displayName() { return "Check Health"; }
	@Override public String description() { return "Ask how your companion is feeling right now."; }
	@Override public List<TaskParamSpec> parameters() { return List.of(); }

	@Override
	public RequestResult evaluate(RequestContext ctx) {
		float hp = ctx.companion().health();
		int bag = ctx.companion().inventoryItemCount();
		return RequestResult.fulfilled(
				"I'm at " + Math.round(hp) + " HP with " + bag + " items in my bag!",
				VoiceEvent.GREETING);
	}
}
```

### Шаг 2. Зарегистрируй обработчик
- Внутри SoulMate — `registries.registerRequestHandler(new AskStatusRequest());` в `SoulMateCoreAddon.java`.
- В стороннем аддоне — внутри `SoulMateAddon.register(SoulMateRegistries)`.

Править `CompanionMenuScreen`, пакеты или `CompanionEntity` не нужно!

---

## 2.5. Как добавить новую автономную привычку, реакцию на мир или взаимодействие (`UtilityImpulse`) за 3 минуты

В **Мозге v2** всё свободное поведение Друга управляется через `UtilityImpulseRegistry` + `UtilityDirector` (приоритет `400`).
Чтобы добавить новую реакцию (например, укрытие от дождя, приветствие при `Shift`, любопытство к костру или социальную реплику), **не нужно править ни `CompanionBrain`, ни BT-дерево, ни 3D A***:

1. Создай 1 класс, реализующий `com.soulmate.api.mind.UtilityImpulse`.
2. Используй читабельные суб-фасады `ctx.companion().body()`, `motor()`, `world()`, `bag()`, `social()`, `mind()`, `orders()`.
3. Для локализуемых реплик используй `ctx.companion().social().notifyOwnerLocalized("message.myaddon.key")` + ключи в `assets/<ns>/lang/ru_ru.json` и `en_us.json`.

```java
package com.example.myaddon;

import com.soulmate.api.bt.BtContext;
import com.soulmate.api.bt.BtNode;
import com.soulmate.api.bt.BtStatus;
import com.soulmate.api.mind.EpisodicMemoryView;
import com.soulmate.api.mind.ImpulseScore;
import com.soulmate.api.mind.MindState;
import com.soulmate.api.mind.OwnerActivity;
import com.soulmate.api.mind.UtilityImpulse;
import com.soulmate.api.mind.WorldSituation;
import net.minecraft.resources.Identifier;

public final class GreetOnCrouchImpulse implements UtilityImpulse {
	public static final Identifier ID = Identifier.fromNamespaceAndPath("myaddon", "greet_crouch");

	@Override public Identifier id() { return ID; }

	@Override
	public ImpulseScore evaluate(BtContext ctx, WorldSituation sit, MindState mind, EpisodicMemoryView mem) {
		if (sit.ownerPresent() && sit.ownerActivity() == OwnerActivity.CROUCHING && sit.ownerDistanceSq() <= 25.0) {
			// score=0.78, minCommit=15 тиков, cooldown=100 тиков
			return ImpulseScore.of(0.78, 15, 100, "owner_crouch_greeting");
		}
		return ImpulseScore.NONE;
	}

	@Override
	public BtNode createNode(BtContext ctx) {
		return new BtNode() {
			@Override
			public BtStatus tick(BtContext c) {
				var body = c.companion().body();
				var social = c.companion().social();
				body.lookAt(social.ownerX(), social.ownerEyeY(), social.ownerZ());
				body.setCrouching(true);
				body.swingHand();
				c.companion().mind().adjustTrust(0.5f);
				return BtStatus.SUCCESS;
			}

			@Override
			public void onStop(BtContext c) {
				c.companion().body().setCrouching(false);
			}
		};
	}
}
```

Регистрация — одна строка: `registries.registerUtilityImpulse(new GreetOnCrouchImpulse());` (в `SoulMateCoreAddon` или в твоём аддоне `SoulMateAddon`).

---

## 3. Как добавить свои голоса (без кода и без модов)

1. Открой папку `config/soulmate/voices/` в директории игры.
2. Создай подпапку с именем пака в нижнем регистре, например: `config/soulmate/voices/my_voice/`.
3. Положи туда **mono (1 канал) OGG Vorbis** файлы:
   - `greeting.ogg`
   - `agree.ogg`
   - `task_done.ogg`
   - `decline.ogg`
   - `hurt.ogg`
4. *(Опционально)* Добавь `pack.json`:
   ```json
   {
     "displayName": "My Custom Voice",
     "gender": "soulmate:female"
   }
   ```
5. Нажми кнопку **`Reload`** в экране настройки Друга (`/companion customize`) или выполни команду `/companion voices` — перезапуск игры не нужен.

---

## 4. Как написать внешний аддон к SoulMate (`soulmate_addon`)

1. В `fabric.mod.json` твоего мода объяви entrypoint `"soulmate_addon"`:
   ```json
   "entrypoints": {
     "soulmate_addon": [
       "com.example.myaddon.MySoulMateAddon"
     ]
   }
   ```
2. Реализуй интерфейс `com.soulmate.api.SoulMateAddon`:
   ```java
   public final class MySoulMateAddon implements SoulMateAddon {
       @Override
       public void register(SoulMateRegistries registries) {
           registries.registerTask(GatherLootTask.definition());
           registries.registerRequestHandler(new AskStatusRequest());
           // Можно также регистрировать:
           // registries.registerUtilityImpulse(new GreetOnCrouchImpulse());
           // registries.registerReactionRule(new MyMicroReaction());
           // registries.registerMechanic(new MyThirstMechanic());
           // registries.registerReflex(new MyReflex());
           // registries.registerTacticalAdvisor(new MyAdvisor());
           // registries.registerMovementRule(new MyAStarRule());
           // registries.registerBehaviorBranch(new BehaviorBranch(id, 250, MyBranch::new));
           // registries.registerSensor(new MySensor());
           // registries.registerGenderProfile(...);
           // registries.registerVoicePack(...);
       }
   }
   ```
3. Используй только публичный пакет `com.soulmate.api.*` и всегда указывай свой namespace (`myaddon:...`).
4. Подписывайся на жизненный цикл через `SoulMateEvents` (`onCompanionSpawned`, `onCompanionDied`, `onTaskStarted`, `onTaskCompleted`, `onTaskFailed`, `onRequestHandled`).
5. Для добавления совместимых с Другом съедобных предметов из других модов расширяй датапак-тег `data/soulmate/tags/item/companion_edible.json`.

---

## 5. Как расширить единый «Мозг» (`CompanionBrain`) за 3 минуты

После объединения ядра в 4-слойный `CompanionBrain` любую новую «умную» реакцию, тактику обхода или способ передвижения можно подключить **одним классом** без правок в `CompanionEntity`, `MoveToPosNode` или `TerrainAnalyzer`:

### А. Новый проактивный рефлекс (`CompanionReflex`)
Рефлексы выполняются в ветке `ReflexBranchNode` (приоритет `80`) поверх обычных приказов (например: тушение огня, уступание дороги строящемуся игроку, выход из ямы):
```java
registries.registerReflex(new CompanionReflex() {
    @Override public Identifier id() { return Identifier.fromNamespaceAndPath("myaddon", "dodge_tnt"); }
    @Override public int priority() { return 15; } // 10 = огонь, 40 = стройка, 60 = яма
    @Override public boolean shouldTrigger(CompanionView view, long now) { return /* условие */; }
    @Override public BtNode createAction(CompanionView view, long now) { return new MyDodgeNode(); }
});
```

### Б. Новая тактика обхода преграды (`TacticalAdvisor`)
Вызывается автоматически из `MoveToPosNode`, когда 3D A* возвращает `UNREACHABLE`. Возвращает готовый исполняемый `BtNode`:
```java
registries.registerTacticalAdvisor(new TacticalAdvisor() {
    @Override public Identifier id() { return Identifier.fromNamespaceAndPath("myaddon", "place_ladder"); }
    @Override public int priority() { return 90; }
    @Override public Optional<TacticalPlan> advise(TacticalContext ctx) {
        return Optional.of(TacticalPlan.custom("place_ladder", () -> new MyPlaceLadderNode(ctx.goalTarget())));
    }
});
```

### В. Новое правило движения в 3D A* (`MovementRule`)
Чистая Java без зависимостей от клиента — автоматически кэшируется в отсортированном массиве (`MovementRuleRegistry`) без аллокаций в горячем цикле A*:
```java
registries.registerMovementRule(new MovementRule() {
    @Override public Identifier id() { return Identifier.fromNamespaceAndPath("myaddon", "parkour_sprint"); }
    @Override public int priority() { return 25; }
    @Override public void generate(MovementContext ctx, NeighborConsumer out) {
        // Генерирует дополнительные MoveStep переходы
    }
});
```

### Г. Многошаговый паттерн через `PatternBuilder` + микро-реакция `ReactionRule` + новая механика `CompanionMechanic` (Мозг v2.1)
1. **Многошаговый паттерн за 6 строк (`PatternBuilder`):**
   ```java
   BtNode pattern = PatternBuilder.create()
           .walkTo(flowerPos, 1.8)
           .face(flowerPos)
           .posture(Posture.CURIOUS_CROUCH)
           .waitTicks(30)
           .gesture(Gesture.INSPECT, 20)
           .build(); // onStop() автоматически сбрасывает Posture.NEUTRAL и останавливает навигацию
   ```
2. **Не прерывающая микро-реакция (`ReactionRule` + `BrainEventBus`):**
   ```java
   registries.registerReactionRule(new ReactionRule() {
       @Override public Identifier id() { return Identifier.fromNamespaceAndPath("myaddon", "rain_shiver"); }
       @Override public long cooldownTicks() { return 200L; }
       @Override public boolean matches(BrainEvent ev, WorldSituation sit) { return ev.type() == MemoryEventType.WEATHER_CHANGED; }
       @Override public void react(CompanionView view, BrainEvent ev) { view.body().setExpressionMood(ExpressionMood.WORRIED); }
   });
   ```
3. **Новая периодическая механика (жажда, выносливость, температура и т.д. — `CompanionMechanic`):**
   ```java
   registries.registerMechanic(new CompanionMechanic() {
       @Override public Identifier id() { return Identifier.fromNamespaceAndPath("myaddon", "thirst"); }
       @Override public int intervalTicks() { return 20; } // 1 Hz
       @Override public void tick(CompanionView view, long gameTime) { /* обновление состояния */ }
   });
   ```
