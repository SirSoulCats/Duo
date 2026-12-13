/**
 * Тесты firestore.rules против локального эмулятора Firestore.
 *
 * Запуск (из rules-tests/):
 *   npx firebase-tools emulators:exec --only firestore --project demo-duo-rules "npm test"
 *
 * Проект «demo-duo-rules» — префикс demo-, реальный проект Firebase НЕ нужен
 * и НЕ используется. Каждый тест описывает НАМЕРЕНИЕ, задокументированное
 * комментариями в firestore.rules (изоляция семей, фантомные профили, join
 * вторым участником). Если тест падает — в правилах есть дыра или расхождение
 * с задокументированным намерением; тест НЕ ослабляется, чинятся правила.
 */
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { after, before, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from '@firebase/rules-unit-testing';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  setDoc,
  updateDoc,
} from 'firebase/firestore';

const RULES_PATH = fileURLToPath(new URL('../../firestore.rules', import.meta.url));
const RULES = readFileSync(RULES_PATH, 'utf8');

let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-duo-rules',
    firestore: { rules: RULES, host: '127.0.0.1', port: 8080 },
  });
});

after(async () => {
  await env.cleanup();
});

const alice = { uid: 'alice' };
const bob = { uid: 'bob' };
const mallory = { uid: 'mallory' };

/** Полный документ семьи, как его создаёт приложение (см. FamilyRepository). */
function familyData(overrides = {}) {
  return {
    createdByUid: 'alice',
    memberUids: ['alice'],
    memberCount: 1,
    inviteCode: 'INVITE1',
    name: 'Наш дом',
    ...overrides,
  };
}

async function seed(fn) {
  await env.withSecurityRulesDisabled(async (context) => {
    await fn(context);
  });
}

describe('users/{uid} — профили', () => {
  it('без входа: чтение профиля запрещено', async () => {
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'users', 'alice'), { name: 'Алиса' });
    });
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'users', 'alice')));
  });

  it('владелец читает и пишет свой профиль', async () => {
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'users', 'alice'), { name: 'Алиса' });
    });
    await assertSucceeds(getDoc(doc(env.authenticatedContext('alice').firestore(), 'users', 'alice')));
    await assertSucceeds(
      setDoc(doc(env.authenticatedContext('alice').firestore(), 'users', 'alice'), { name: 'Алиса 2' }),
    );
  });

  it('чужой залогиненный аккаунт не читает профиль', async () => {
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'users', 'alice'), { name: 'Алиса' });
    });
    await assertFails(getDoc(doc(env.authenticatedContext('bob').firestore(), 'users', 'alice')));
  });

  it('профиль нельзя удалить', async () => {
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'users', 'alice'), { name: 'Алиса' });
    });
    await assertFails(deleteDoc(doc(env.authenticatedContext('alice').firestore(), 'users', 'alice')));
  });

  it('посторонний не может создать документ профиля за другого', async () => {
    await assertFails(setDoc(doc(env.authenticatedContext('mallory').firestore(), 'users', 'alice'), { name: 'x' }));
  });
});

describe('families/{id} — карточка семьи', () => {
  it('создание: только себя единственным участником, memberCount = 1', async () => {
    await assertSucceeds(
      setDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famCreate'), familyData()),
    );
    // Нельзя создать семью, записав туда сразу двоих или чужой uid
    await assertFails(
      setDoc(
        doc(env.authenticatedContext('alice').firestore(), 'families', 'famBad1'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      ),
    );
    await assertFails(
      setDoc(
        doc(env.authenticatedContext('alice').firestore(), 'families', 'famBad2'),
        familyData({ createdByUid: 'bob' }),
      ),
    );
    // …а создать СВОЮ семью (себя единственным участником) — можно
    await assertSucceeds(
      setDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famMallorySolo'), familyData({ createdByUid: 'mallory', memberUids: ['mallory'] })),
    );
  });

  it('чтение семьи с одним участником разрешено вошедшему (поиск по invite-коду)', async () => {
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'families', 'famSolo'), familyData());
    });
    await assertSucceeds(getDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famSolo')));
    await assertSucceeds(getDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famSolo')));
    // …но не без входа
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'families', 'famSolo')));
  });

  it('чтение семьи с двумя участниками — только для участников', async () => {
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famDuo'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
    });
    await assertSucceeds(getDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famDuo')));
    await assertSucceeds(getDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famDuo')));
    await assertFails(getDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famDuo')));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'families', 'famDuo')));
  });

  it('присоединение вторым: 1 → 2 со своим uid, inviteCode не менять', async () => {
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'families', 'famJoin'), familyData());
    });
    // Валидный join
    await assertSucceeds(
      updateDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famJoin'), {
        memberUids: ['alice', 'bob'],
        memberCount: 2,
      }),
    );
    // Нельзя присоединиться третьим к уже двоим
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famDuo2'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
    });
    await assertFails(
      updateDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famDuo2'), {
        memberUids: ['alice', 'bob', 'mallory'],
        memberCount: 3,
      }),
    );
    // Нельзя при join сменить inviteCode
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'families', 'famJoin2'), familyData());
    });
    await assertFails(
      updateDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famJoin2'), {
        memberUids: ['alice', 'bob'],
        memberCount: 2,
        inviteCode: 'HACKED',
      }),
    );
    // Без входа — никак
    await assertFails(
      updateDoc(doc(env.unauthenticatedContext().firestore(), 'families', 'famJoin2'), {
        memberUids: ['alice', 'bob'],
        memberCount: 2,
      }),
    );
  });

  it('участник обновляет семью, посторонний — нет', async () => {
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famUpd'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
    });
    await assertSucceeds(
      updateDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famUpd'), { name: 'Дом 2' }),
    );
    await assertFails(
      updateDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famUpd'), { name: 'x' }),
    );
    await assertFails(
      updateDoc(doc(env.unauthenticatedContext().firestore(), 'families', 'famUpd'), { name: 'x' }),
    );
  });

  it('карточку семьи нельзя удалить (в т.ч. участнику)', async () => {
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famDel'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
    });
    await assertFails(deleteDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famDel')));
    await assertFails(deleteDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famDel')));
    await assertFails(deleteDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famDel')));
  });
});

describe('families/{id}/members/{memberId} — зеркала профилей', () => {
  it('создание своего зеркала — владелец документа; в одиночной семье — и второй участник', async () => {
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'families', 'famM1'), familyData());
    });
    // Основатель создаёт своё зеркало
    await assertSucceeds(
      setDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famM1', 'members', 'alice'), { nickname: 'А' }),
    );
    // Присоединяющийся (ещё не участник) создаёт своё зеркало при memberCount == 1
    await assertSucceeds(
      setDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famM1', 'members', 'bob'), { nickname: 'Б' }),
    );
    // Правила разрешают посадить СВОЁ зеркало в одиночную семью (это precondition
    // присоединения; до join документ — фантом, чистит FamilyDataSanitizer).
    await assertSucceeds(
      setDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famM1', 'members', 'mallory'), { nickname: 'М' }),
    );
    // А в семье с двумя участниками посторонний своё зеркало создать не может
    await seed(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'families', 'famMpair'), familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }));
    });
    await assertFails(
      setDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famMpair', 'members', 'mallory'), { nickname: 'М' }),
    );
    // Нельзя создать зеркало за чужого uid
    await assertFails(
      setDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famM1', 'members', 'alice'), { nickname: 'x' }),
    );
    // Нельзя создать зеркало в несуществующей семье (get() в правилах упадёт)
    await assertFails(
      setDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famNoSuch', 'members', 'alice'), { nickname: 'x' }),
    );
  });

  it('чтение зеркал — только участникам семьи', async () => {
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famM2'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
      await setDoc(doc(ctx.firestore(), 'families', 'famM2', 'members', 'alice'), { nickname: 'А' });
      await setDoc(doc(ctx.firestore(), 'families', 'famM2', 'members', 'bob'), { nickname: 'Б' });
    });
    await assertSucceeds(getDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famM2', 'members', 'alice')));
    await assertSucceeds(getDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famM2', 'members', 'bob')));
    await assertFails(getDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famM2', 'members', 'alice')));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'families', 'famM2', 'members', 'alice')));
  });

  it('обновление зеркала — участникам (customNicknameByPartner)', async () => {
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famM3'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
      await setDoc(doc(ctx.firestore(), 'families', 'famM3', 'members', 'alice'), { nickname: 'А' });
    });
    await assertSucceeds(
      updateDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famM3', 'members', 'alice'), { customNicknameByPartner: 'Мой' }),
    );
    await assertFails(
      updateDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famM3', 'members', 'alice'), { customNicknameByPartner: 'x' }),
    );
  });

  it('удаление — только фантомного профиля (не свой и не из memberUids)', async () => {
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famM4'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
      await setDoc(doc(ctx.firestore(), 'families', 'famM4', 'members', 'alice'), { nickname: 'А' });
      await setDoc(doc(ctx.firestore(), 'families', 'famM4', 'members', 'bob'), { nickname: 'Б' });
      // Фантом: тестовая половинка, вычищается санитайзером
      await setDoc(doc(ctx.firestore(), 'families', 'famM4', 'members', 'phantom'), { nickname: 'Ф' });
    });
    // Фантома можно удалить
    await assertSucceeds(deleteDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famM4', 'members', 'phantom')));
    // Настоящего участника — нельзя
    await assertFails(deleteDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famM4', 'members', 'bob')));
    // Свой собственный профиль — нельзя
    await assertFails(deleteDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famM4', 'members', 'alice')));
    // Посторонний не может ничего удалить
    await assertFails(deleteDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famM4', 'members', 'phantom')));
  });
});

describe('Всё остальное внутри семьи (задачи, покупки, статусы…)', () => {
  it('участники читают и пишут, посторонние и гости — нет', async () => {
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famDocs'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
      await setDoc(doc(ctx.firestore(), 'families', 'famDocs', 'tasks', 't1'), { title: 'Купить' });
    });
    await assertSucceeds(getDoc(doc(env.authenticatedContext('alice').firestore(), 'families', 'famDocs', 'tasks', 't1')));
    await assertSucceeds(getDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famDocs', 'tasks', 't1')));
    await assertSucceeds(
      setDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famDocs', 'tasks', 't2'), { title: 'Новая' }),
    );
    await assertFails(getDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famDocs', 'tasks', 't1')));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'families', 'famDocs', 'tasks', 't1')));
    await assertFails(
      setDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famDocs', 'tasks', 't3'), { title: 'x' }),
    );
    // Семьи без участия mallory — в её «чужих» поддокументах тоже пусто
    await assertFails(getDocs(query(collection(env.authenticatedContext('mallory').firestore(), 'families', 'famDocs', 'tasks'))));
  });

  it('вложенная глубина (статусы/документы) — те же правила участников', async () => {
    await seed(async (ctx) => {
      await setDoc(
        doc(ctx.firestore(), 'families', 'famDeep'),
        familyData({ memberUids: ['alice', 'bob'], memberCount: 2 }),
      );
      await setDoc(doc(ctx.firestore(), 'families', 'famDeep', 'members', 'alice', 'extras', 'e1'), { v: 1 });
    });
    await assertSucceeds(
      getDoc(doc(env.authenticatedContext('bob').firestore(), 'families', 'famDeep', 'members', 'alice', 'extras', 'e1')),
    );
    await assertFails(
      getDoc(doc(env.authenticatedContext('mallory').firestore(), 'families', 'famDeep', 'members', 'alice', 'extras', 'e1')),
    );
  });
});

describe('Вне схемы — запрещено по умолчанию', () => {
  it('несуществующая верхнеуровневая коллекция недоступна даже залогиненному', async () => {
    await assertFails(getDoc(doc(env.authenticatedContext('alice').firestore(), 'secrets', 's1')));
    await assertFails(setDoc(doc(env.authenticatedContext('alice').firestore(), 'secrets', 's1'), { v: 1 }));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'secrets', 's1')));
  });
});
