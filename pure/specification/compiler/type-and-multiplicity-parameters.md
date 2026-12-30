# Type and multiplicity parameters

- [1. Variance](#1-variance)
  - [1.1 A function given to a function](#11-a-function-given-to-a-function)
  - [1.2 Multiplicities](#12-multiplicities)
  - [1.3 Parameters of a class](#13-parameters-of-a-class)
    - [1.3.1 Covariant: `T`](#131-covariant-t)
    - [1.3.2 Contravariant: `-T`](#132-contravariant--t)
    - [1.3.3 Invariant: `=T`](#133-invariant-t)
    - [1.3.4 Multiplicity parameters: `m`, `-m`, `=m`](#134-multiplicity-parameters-m--m-m)
- [2. Who chooses the type?](#2-who-chooses-the-type)
  - [2.1 Type parameters](#21-type-parameters)
    - [2.1.1 A written type](#211-a-written-type)
    - [2.1.2 A type parameter of the function](#212-a-type-parameter-of-the-function)
      - [2.1.2.1 A type found from several arguments](#2121-a-type-found-from-several-arguments)
    - [2.1.3 A type parameter of the function type](#213-a-type-parameter-of-the-function-type)
      - [2.1.3.1 A lambda with type parameters of its own](#2131-a-lambda-with-type-parameters-of-its-own)
    - [2.1.4 Which one to write](#214-which-one-to-write)
  - [2.2 Multiplicity parameters](#22-multiplicity-parameters)
    - [2.2.1 A written multiplicity](#221-a-written-multiplicity)
    - [2.2.2 A multiplicity parameter of the function](#222-a-multiplicity-parameter-of-the-function)
    - [2.2.3 A multiplicity parameter of the function type](#223-a-multiplicity-parameter-of-the-function-type)
    - [2.2.4 Which one to write](#224-which-one-to-write)
- [Where it is tested](#where-it-is-tested)

## 1. Variance

### 1.1 A function given to a function

A function may take another function as a parameter:

```pure
function run(f: Function<{Dog[1]->Dog[1]}>[1]): String[1]
{
  $f->eval(^Dog(name = 'Rex', breed = 'Beagle')).breed
}
```

`run` expects a function from `Dog` to `Dog`. It gives it a `Dog`, and reads the `breed` of what comes back. Which
functions can it be given?

> [!IMPORTANT]
> <p align="center">
> <b>The given function must accept everything the receiver may pass to it, so its parameters can be wider;</b><br>
> <b>and the receiver must be able to use whatever comes back, so its return type can be narrower.</b>
> </p>

With a class above `Dog`, one below, and the two ends that every type is between:

```text
  ┌─────────────────────┐    wider
  │         Any         │      ▲         top type: every type fits it
  └─────────────────────┘      │
             △                 │
             │                 │
  ┌─────────────────────┐      │
  │       Animal        │      │
  ├─────────────────────┤      │
  │ name: String[1]     │      │
  └─────────────────────┘      │
             △                 │
             │                 │
  ┌─────────────────────┐      │
  │         Dog         │      │
  ├─────────────────────┤      │
  │ breed: String[1]    │      │
  └─────────────────────┘      │
             △                 │
             │                 │
  ┌─────────────────────┐      │
  │       Poodle        │      │
  ├─────────────────────┤      │
  │ curls: Integer[1]   │      │
  └─────────────────────┘      │
             △                 │
             │                 │
  ┌─────────────────────┐      │
  │         Nil         │      ▼         bottom type: it fits every type
  └─────────────────────┘    narrower
```

| The given function has | as its parameter | as its return type |
|---|---|---|
| `Animal`, wider | ✅ a `Dog` is an `Animal` | ❌ an `Animal` has no `breed` |
| `Dog` | ✅ | ✅ |
| `Poodle`, narrower | ❌ Rex is not a `Poodle` | ✅ a `Poodle` is a `Dog` |

```pure
run({x: Dog[1] | $x})                                                        // ✅ exact match
run({x: Animal[1] | ^Dog(name = $x.name, breed = 'Pug')})                    // ✅ a wider parameter
run({x: Poodle[1] | $x})                                                     // ❌ a narrower parameter
run({x: Dog[1] | ^Poodle(name = $x.name, breed = 'Poodle', curls = 9)})      // ✅ a narrower return type
run({x: Dog[1] | ^Animal(name = $x.name)})                                   // ❌ a wider return type
run({x: Animal[1] | ^Poodle(name = $x.name, breed = 'Poodle', curls = 9)})   // ✅ both at once
```

The two ends give the type of every function from one value to one value: the narrowest parameter, and the widest
return type.

```pure
function everyFunction(f: Function<{Nil[1]->Any[1]}>[1]): Any[1]
{
  $f
}
```

```pure
everyFunction({x: Dog[1] | $x})                    // ✅
everyFunction({x: Poodle[1] | $x.curls})           // ✅
everyFunction({s: String[1] | $s->length()})       // ✅
```

It accepts them all, and cannot call them with `eval`: no value is a `Nil`. [Multiplicities](#12-multiplicities) shows what it
can do with them.

These directions have names:

| | Where a `Dog` is expected | Name |
|---|---|---|
| Return type, after the arrow | `Dog` or narrower | covariant |
| Parameter, before the arrow | `Dog` or wider | contravariant |
| Both at once | `Dog` only | invariant |

Each function around a type changes the direction, so that two of them cancel out. Below, `f` is given a function which
takes a `Dog`. It is `f` that provides this `Dog`, so it may provide something narrower:

```pure
function takesAFunction(f: Function<{Function<{Dog[1]->Any[1]}>[1]->Any[1]}>[1]): Any[1]
{
  $f->eval({d: Dog[1] | $d.breed})
}
```

```pure
takesAFunction({g: Function<{Poodle[1]->Any[1]}>[1] | $g->eval(^Poodle(name = 'Max', breed = 'Poodle', curls = 9))})    // ✅ g is given a Dog
takesAFunction({g: Function<{Animal[1]->Any[1]}>[1] | $g->eval(^Animal(name = 'Tom'))})                                 // ❌ g would be given Tom
```

### 1.2 Multiplicities

A multiplicity is narrower than another when it allows fewer numbers of values. `[*]` is at the top, as `Any` is, and
`[!]` at the bottom, as `Nil` is:

```text
                    [*]                        wider       top: every multiplicity fits it
                 ╱       ╲                       ▲
           [0..1]         [1..*]                 │
          ╱      ╲       ╱      ╲                │
       [0]          [1]          [2]             │
          ╲          │          ╱                ▼
                    [!]                       narrower     bottom: it fits every multiplicity
```

Others such as `[2..5]` are in between in the same way. No number of values satisfies `[!]`.

The variance is the same as for types: a parameter can be wider, a return multiplicity narrower.

```pure
function givesMany(f: Function<{->String[*]}>[1]): String[*]
{
  $f->eval()
}

function givesOne(f: Function<{->String[1]}>[1]): String[1]
{
  $f->eval()
}

function takesOne(f: Function<{String[1]->Any[1]}>[1]): Any[1]
{
  $f->eval('a')
}

function takesMany(f: Function<{String[*]->Any[1]}>[1]): Any[1]
{
  $f->eval(['a', 'b'])
}
```

```pure
givesMany({| 'a'})                       // ✅ one value where any number is expected
givesOne({| ['a', 'b']})                 // ❌ two values where one is expected
takesOne({s: String[*] | $s->size()})    // ✅ it accepts one value
takesMany({s: String[1] | $s})           // ❌ it would be given two values
```

With the ends of both, `Function<{Nil[!]->Any[*]}>` is the type of every function with one parameter, whatever its types
and its multiplicities. A function which takes one can look at it, for example to read the name of its parameter:

```pure
function parameterName(f: Function<{Nil[!]->Any[*]}>[1]): String[*]
{
  let type = $f->genericType().typeArguments->toOne()->cast(@platform::pure::metamodel::type::generics::GenericTypeValue).type->toOne();
  $type->cast(@platform::pure::metamodel::type::FunctionType).parameters.name;
}
```

```pure
parameterName({s: String[1] | $s})              // ✅ 's'
parameterName({t: String[0..1] | $t})           // ✅ 't'
parameterName({i: Integer[*] | $i->size()})     // ✅ 'i'
```

It cannot call it with `eval`, as nothing says what `f` takes:

```pure
// ❌ 'one' is not a Nil, and one value is not [!]
function callsWhatItDoesNotKnow(f: Function<{Nil[!]->Any[*]}>[1]): Any[*]
{
  $f->eval('one')
}
```

When it knows more than the type says, there are two ways to call it:

```pure
function callAfterACast(f: Function<{Nil[!]->Any[*]}>[1]): Any[*]
{
  $f->cast(@Function<{String[1]->Any[*]}>)->eval('one')
}

function callWithEvaluate(f: Function<{Nil[!]->Any[*]}>[1]): Any[*]
{
  $f->evaluate(list('one'))
}
```

```pure
callAfterACast({s: String[1] | $s->length()})       // ✅ 3
callWithEvaluate({s: String[1] | $s->length()})     // ✅ 3
```

`cast` states what `f` takes, and `evaluate` takes one list of values for each parameter, of any type. The compiler no longer
checks that `f` accepts a `String`: both also compile when given `{i: Integer[1] | $i + 1}`, and the mistake can only show
when they are run.

### 1.3 Parameters of a class

The parameters of a class are chosen where its type is written: `Producer<Integer>`. What matters then is whether a
`Producer<Integer>` fits where a `Producer<Number>` is expected: the variance of `T`.

In a function type, the arrow says it. A class has no arrow, and says it with a mark:

| Mark | Variance | The class | Fits where a `C<Number>` is expected |
|---|---|---|---|
| `T` | [covariant](#131-covariant-t) | gives values of type `T` | `C<Number>` or narrower, such as `C<Integer>` |
| `-T` | [contravariant](#132-contravariant--t) | takes values of type `T` | `C<Number>` or wider, such as `C<Any>` |
| `=T` | [invariant](#133-invariant-t) | does both | `C<Number>` only |

A function has no marks: a call chooses one type for each of its parameters, and checks all the places where it is used.

#### 1.3.1 Covariant: `T`

The class gives values of type `T`. Who reads a `Number` can be given an `Integer`:

```pure
Class Producer<T>
{
  value: T[1];
}

function read(p: Producer<Number>[1]): Number[1]
{
  $p.value
}

function readInteger(p: Producer<Integer>[1]): Integer[1]
{
  $p.value
}
```

```pure
read(^Producer<Integer>(value = 1))              // ✅ an Integer is a Number
readInteger(^Producer<Number>(value = 1.5))      // ❌ 1.5 is not an Integer
```

A class cannot take a `T` that has no mark. If it could, a `TakesWithoutAMark<Integer>` would fit for a
`TakesWithoutAMark<Number>`, and be given `1.5`:

```pure
// ❌ T has no mark, and the function takes it
Class TakesWithoutAMark<T>
{
  takes: Function<{T[1]->Any[*]}>[1];
}
```

#### 1.3.2 Contravariant: `-T`

The class takes values of type `T`. Who has an `Integer` to give can use what takes any `Number`:

```pure
Class Consumer<-T>
{
  takes: Function<{T[1]->Any[*]}>[1];
}

function give(c: Consumer<Integer>[1]): Any[*]
{
  $c.takes->eval(1)
}

function giveNumber(c: Consumer<Number>[1]): Any[*]
{
  $c.takes->eval(1.5)
}
```

```pure
give(^Consumer<Number>(takes = {n: Number[1] | $n}))              // ✅ it takes any Number
giveNumber(^Consumer<Integer>(takes = {i: Integer[1] | $i}))      // ❌ it would be given 1.5
```

#### 1.3.3 Invariant: `=T`

The class does both. In an `Aggregate`, `map` gives the values that `reduce` takes:

```pure
Class Aggregate<=T>
{
  map: Function<{Any[1]->T[1]}>[1];
  reduce: Function<{T[*]->Any[1]}>[1];
}

function count(): Aggregate<Integer>[1]
{
  ^Aggregate<Integer>(map = {x: Any[1] | 1}, reduce = {i: Integer[*] | $i->size()})
}

function half(): Aggregate<Number>[1]
{
  ^Aggregate<Number>(map = {x: Any[1] | 0.5}, reduce = {n: Number[*] | $n->size()})
}
```

Neither fits for the other. One fails on what `reduce` takes, the other on what `map` gives:

```pure
function reduceNumbers(a: Aggregate<Number>[1]): Any[1]
{
  $a.reduce->eval([1.5, 2.5])
}

function mapToInteger(a: Aggregate<Integer>[1]): Integer[1]
{
  $a.map->eval('row')
}
```

```pure
reduceNumbers(half())      // ✅ exact match
reduceNumbers(count())     // ❌ reduce would be given 1.5
mapToInteger(count())      // ✅ exact match
mapToInteger(half())       // ❌ map would give 0.5
```

**Any aggregate: `Aggregate<?>`.** As only the exact type fits, no `T` can stand for a list of different aggregates, not even
`Any`. This is what `?` is for: it says that each has a `T`, which is not known here.

```pure
function aggregate<T>(a: Aggregate<T>[1], rows: Any[*]): Any[1]
{
  $a.reduce->eval($rows->map(row | $a.map->eval($row)))
}

function aggregateAll(all: Aggregate<?>[*], rows: Any[*]): Any[*]
{
  $all->map(a | aggregate($a, $rows))
}

function aggregateAllOfAny(all: Aggregate<Any>[*], rows: Any[*]): Any[*]
{
  $all->map(a | aggregate($a, $rows))
}
```

```pure
aggregateAll([count(), half()], ['row 1', 'row 2'])          // ✅ one of Integer, one of Number
aggregateAllOfAny([count(), half()], ['row 1', 'row 2'])     // ❌ neither is an Aggregate<Any>
```

`aggregateAll` hands each aggregate to `aggregate`, where its type has a name, `T`: what `map` gives is then known to be what
`reduce` takes. It cannot call `reduce` itself, as it does not know what to give it:

```pure
// ❌ 'one' is not known to be of the type that reduce takes
function reducesWithoutKnowing(a: Aggregate<?>[1]): Any[1]
{
  $a.reduce->eval('one')
}
```

#### 1.3.4 Multiplicity parameters: `m`, `-m`, `=m`

A multiplicity parameter has the same marks, with the same meaning. They come after the bar:

| Mark | Variance | The class | Fits where a `C<\|1..*>` is expected |
|---|---|---|---|
| `m` | covariant | gives `[m]` values | `C<\|1..*>` or narrower, such as `C<\|1>` |
| `-m` | contravariant | takes `[m]` values | `C<\|1..*>` or wider, such as `C<\|*>` |
| `=m` | invariant | does both | `C<\|1..*>` only |

**Covariant: `m`.** Who reads any number of values can be given one:

```pure
Class Source<|m>
{
  values: String[m];
}

function readMany(s: Source<|*>[1]): String[*]
{
  $s.values
}

function readOne(s: Source<|1>[1]): String[1]
{
  $s.values
}
```

```pure
readMany(^Source<|1>(values = 'a'))               // ✅ one value is any number of values
readOne(^Source<|*>(values = ['a', 'b']))         // ❌ these are two values
```

A class cannot take `[m]` values when `m` has no mark:

```pure
// ❌ m has no mark, and the function takes it
Class TakesManyWithoutAMark<|m>
{
  takes: Function<{String[m]->Any[*]}>[1];
}
```

**Contravariant: `-m`.** Who has one value to give can use what takes any number of them:

```pure
Class Sink<|-m>
{
  takes: Function<{String[m]->Any[*]}>[1];
}

function giveOne(s: Sink<|1>[1]): Any[*]
{
  $s.takes->eval('a')
}

function giveTwo(s: Sink<|*>[1]): Any[*]
{
  $s.takes->eval(['a', 'b'])
}
```

```pure
giveOne(^Sink<|*>(takes = {v: String[*] | $v->size()}))        // ✅ it takes any number of values
giveTwo(^Sink<|1>(takes = {v: String[1] | $v->length()}))      // ❌ it would be given two values
```

**Invariant: `=m`.** A `Step` takes as many values as it gives, so only the exact multiplicity fits:

```pure
Class Step<|=m>
{
  start: String[m];
  next: Function<{String[m]->String[m]}>[1];
}

function stepOfOne(): Step<|1>[1]
{
  ^Step<|1>(start = 'a', next = {v: String[1] | $v + '!'})
}

function stepOfMany(): Step<|*>[1]
{
  ^Step<|*>(start = ['a', 'b'], next = {v: String[*] | $v->concatenate('!')})
}

function stepOnMany(s: Step<|*>[1]): String[*]
{
  $s.next->eval(['a', 'b'])
}

function stepToOne(s: Step<|1>[1]): String[1]
{
  $s.next->eval('a')
}
```

```pure
stepOnMany(stepOfMany())      // ✅ exact match
stepOnMany(stepOfOne())       // ❌ next would be given two values
stepToOne(stepOfOne())        // ✅ exact match
stepToOne(stepOfMany())       // ❌ next would give two values
```

**Any step: `Step<|?>`.** As for types, `?` says that each has an `m`, which is not known here:

```pure
function run<|m>(s: Step<|m>[1]): String[m]
{
  $s.next->eval($s.start)
}

function runAll(all: Step<|?>[*]): String[*]
{
  $all->map(s | run($s))
}

function runAllOfMany(all: Step<|*>[*]): String[*]
{
  $all->map(s | run($s))
}
```

```pure
runAll([stepOfOne(), stepOfMany()])            // ✅ one of [1], one of [*]
runAllOfMany([stepOfOne(), stepOfMany()])      // ❌ the first is not a Step<|*>
```

```pure
// ❌ next is not known to take one value
function stepsWithoutKnowing(s: Step<|?>[1]): Any[*]
{
  $s.next->eval('a')
}
```

## 2. Who chooses the type?

A signature may leave a type or a number of values open: `T` in `T[1]`, `m` in `String[m]`. The place where such a
parameter is declared decides who chooses it.

| Declared by | Example | Chosen by | Must work for every choice |
|---|---|---|---|
| nothing, it is written | `oneString(f: Function<{String[1]->Any[1]}>[1])` | nobody | |
| the function | `linked<T>(f: Function<{T[1]->Any[1]}>[1], v: T[1])` | the caller | the body of `linked` |
| the function type | `anyType(f: Function<<T>{T[1]->Any[1]}>[1])` | the body, at each `eval` | the function given as `f` |

**Whoever does not choose the parameter must cope with every choice.** A call is checked against the signature of the
function, never against its body.

The rule is the same for types and for multiplicities.

### 2.1 Type parameters

#### 2.1.1 A written type

```pure
function oneString(f: Function<{String[1]->Any[1]}>[1]): Any[1]
{
  $f->eval('one')
}
```

`f` is given a `String`, so it has to accept one. It may accept more, as a parameter [can be wider](#11-a-function-given-to-a-function).

```pure
oneString({s: String[1] | $s})           // ✅
oneString({x: Any[1] | $x})              // ✅ a String is an Any
oneString({i: Integer[1] | $i})          // ❌ it does not accept a String
```

#### 2.1.2 A type parameter of the function

```pure
function linked<T>(f: Function<{T[1]->Any[1]}>[1], v: T[1]): Any[1]
{
  $f->eval($v)
}
```

Each call chooses one `T`, and its arguments have to agree on it.

```pure
linked({s: String[1] | $s}, 'a')     // ✅ T is String
linked({x: Any[1] | $x}, 'a')        // ✅
linked({s: String[1] | $s}, 1)       // ❌ an Integer for a function of a String
```

The body does not know `T`. In it, a value of type `T` fits `T` and `Any` only:

```pure
function sameType<T>(v: T[1]): T[1]
{
  $v
}

function toAny<T>(v: T[1]): Any[1]
{
  $v
}
```

```pure
// ❌ a caller may choose another type than String
function callsWithAString<T>(f: Function<{T[1]->Any[1]}>[1]): Any[1]
{
  $f->eval('one')
}
```

The signature to write here is the one of `oneString`: it accepts every function that can be given a `String`.

```pure
// ❌ 'a' is a String, and T may be another type
function returnsAString<T>(v: T[1]): T[1]
{
  'a'
}
```

```pure
// ❌ T may be a type which has no plus
function addsOne<T>(v: T[1]): Any[1]
{
  $v + 1
}
```

##### 2.1.2.1 A type found from several arguments

When several arguments give a `T`, the call chooses a type which fits them all:

```pure
function either<T>(a: T[1], b: T[1]): T[1]
{
  $a
}

function eitherInteger(): Integer[1]
{
  either(1, 2)
}

function eitherOfTwoTypes(): Any[1]
{
  either(1, 'a')
}
```

```pure
// ❌ the T of an Integer and a String is Any
function eitherIsNotAnInteger(): Integer[1]
{
  either(1, 'a')
}
```

When one function gives a `V` and another takes it, what the first gives has to fit what the second takes:

```pure
function reduced<T,V>(values: T[*], map: Function<{T[1]->V[1]}>[1], reduce: Function<{V[*]->Any[1]}>[1]): Any[1]
{
  $reduce->eval($values->map(v | $map->eval($v)))
}
```

```pure
reduced(['a', 'b'], {s: String[1] | $s->length()}, {i: Integer[*] | $i->size()})    // ✅ V is Integer
reduced(['a', 'b'], {s: String[1] | $s->length()}, {x: Any[*] | $x->size()})        // ✅ an Integer is an Any
reduced(['a', 'b'], {s: String[1] | $s->length()}, {t: String[*] | $t->size()})     // ❌ map gives Integers
```

#### 2.1.3 A type parameter of the function type

The parameters of a function type are written before its brace: `Function<<T>{T[1]->Any[1]}>`. They belong to the function
that is held, so that each `eval` chooses them again.

```pure
function anyType(f: Function<<T>{T[1]->Any[1]}>[1]): Any[1]
{
  $f->eval('one');
  $f->eval(1);
}
```

The function given as `f` has to accept a value of any type:

```pure
anyType(x | $x)                          // ✅ the lambda gets a T of its own
anyType({x: Any[1] | $x})                // ✅ Any holds any T
anyType({s: String[1] | $s})             // ❌ it does not accept an Integer
```

`anyType` would refuse the same functions if its body only had `$f->eval('one')`: its signature still promises `f` values
of any type.

##### 2.1.3.1 A lambda with type parameters of its own

**Each call of the lambda chooses `T` again, so `T` has to belong to the lambda itself, and not to the function it is written
in nor to the one it is given to.**

A lambda is a function, and can hold type parameters as a named one does. This one declares a `T`:

```pure
function itself<T>(x: T[1]): T[1]
{
  $x
}
```

In `anyType(x | $x)`, the lambda is the same function without a name. It holds a `T` too, which is not written:

```text
function itself<T>(x: T[1]): T[1] { $x }         the function holds T
               <T>{x: T[1]        | $x }         the lambda holds T: what x | $x stands for, not a syntax
```

The type of each follows from the function: the lambda is a `LambdaFunction<<T>{T[1]->T[1]}>` because it holds a `T`.

The `T` of a lambda is always inferred: nothing says what `x` is, and the function type that `anyType` expects has a `T` there,
so the lambda declares one. A lambda whose parameter has a type, such as `{x: Any[1] | $x}`, holds no `T`, and has to accept any
type by itself.

In the lambda, `T` is a type as any other, which fits only `T` and `Any`:

```pure
anyType(x | $x + 1)                      // ❌ x may be of a type which has no plus
```

The function type can say that the lambda returns what it is given. The result of `eval` is then known:

```pure
function sameType(f: Function<<T>{T[1]->T[1]}>[1]): String[1]
{
  $f->eval('one')
}
```

```pure
sameType(x | $x)                         // ✅ given a String, it returns a String
sameType(x | 1)                          // ❌ an Integer is not a T
```

`T` does not exist outside of the lambda. A call cannot choose it for a parameter of the function:

```pure
function resultOf<V>(f: Function<<T>{T[1]->V[1]}>[1]): V[1]
{
  $f->eval('one')
}
```

```pure
resultOf(x | 1)                          // ✅ V is Integer
resultOf(x | $x)                         // ❌ V would be the T of the lambda
```

#### 2.1.4 Which one to write

| The body | Write |
|---|---|
| gives `f` a `String` | `Function<{String[1]->Any[1]}>` |
| gives `f` a value of the type of another argument | `<T>(f: Function<{T[1]->Any[1]}>[1], v: T[1])` |
| gives `f` values of different types | `Function<<T>{T[1]->Any[1]}>` |

### 2.2 Multiplicity parameters

The rule is the same: `m` plays the part of `T`, and `[*]` the part of `Any`.

#### 2.2.1 A written multiplicity

```pure
function oneValue(f: Function<{String[1]->Any[1]}>[1]): Any[1]
{
  $f->eval('one')
}
```

`f` is given one string, so it has to accept one. It may accept more.

```pure
oneValue({s: String[1] | $s})                 // ✅
oneValue({s: String[0..1] | $s->size()})      // ✅
oneValue({s: String[1..*] | $s->size()})      // ✅
oneValue({s: String[*] | $s->size()})         // ✅
oneValue({s: String[2] | $s->size()})         // ❌ it needs two values
oneValue({s: String[0] | $s->size()})         // ❌ it takes none
```

#### 2.2.2 A multiplicity parameter of the function

```pure
function sameNumber<|m>(f: Function<{String[m]->Any[1]}>[1], v: String[m]): Any[1]
{
  $f->eval($v)
}
```

Each call chooses one `m`, and its arguments have to agree on it.

```pure
sameNumber({s: String[1] | $s}, 'a')                        // ✅ m is 1
sameNumber({s: String[2] | $s->size()}, ['a', 'b'])         // ✅ m is 2
sameNumber({s: String[*] | $s->size()}, ['a', 'b'])         // ✅
sameNumber({s: String[1] | $s}, ['a', 'b'])                 // ❌ two values for a function of one
```

The body does not know `m`. It can hand on what it was given, but cannot assume that `m` is `1`:

```pure
// ❌ a caller may choose an m which does not accept one value, such as 0 or 2
function callsWithOne<|m>(f: Function<{String[m]->Any[1]}>[1]): Any[1]
{
  $f->eval('one')
}
```

The signature to write here is the one of `oneValue`: it accepts every function that can be given one string.

The same holds without a function as a parameter. In the body, `[m]` fits `[m]` and `[*]` only:

```pure
function same<|m>(v: String[m]): String[m]
{
  $v
}

function toMany<|m>(v: String[m]): String[*]
{
  $v
}
```

```pure
// ❌ 'a' is one value, and m may be another number
function returnsOne<|m>(v: String[m]): String[m]
{
  'a'
}
```

```pure
// ❌ m may be another number than 1
function returnedAsOne<|m>(v: String[m]): String[1]
{
  $v
}
```

#### 2.2.3 A multiplicity parameter of the function type

Each `eval` chooses `m` again.

```pure
function anyNumber(f: Function<<|m>{String[m]->Any[1]}>[1]): Any[1]
{
  $f->eval('one');
  $f->eval(['a', 'b']);
  $f->eval([]);
}
```

The function given as `f` has to accept any number of values:

```pure
anyNumber(s | $s->size())                      // ✅ the lambda gets an m of its own
anyNumber({s: String[*] | $s->size()})         // ✅ [*] holds any m
anyNumber({s: String[1] | $s})                 // ❌ it does not accept two values, nor none
anyNumber({s: String[1..*] | $s->size()})      // ❌ it does not accept an empty list
```

`anyNumber` would refuse the same functions if its body only had `$f->eval('one')`: its signature still promises `f` any
number of values.

A lambda gets an `m` of its own as it gets a `T`: see [2.1.3.1](#2131-a-lambda-with-type-parameters-of-its-own).

The function each PCT test receives has both kinds of parameters, `Function<<Z|y>{Function<{->Z[y]}>[1]->Z[y]}>[1]`: one test
evaluates expressions of several types and multiplicities with it.

#### 2.2.4 Which one to write

| The body | Write |
|---|---|
| gives `f` one value | `Function<{String[1]->Any[1]}>` |
| gives `f` as many values as another argument has | `<\|m>(f: Function<{String[m]->Any[1]}>[1], v: String[m])` |
| gives `f` different numbers of values | `Function<<\|m>{String[m]->Any[1]}>` |

## Where it is tested

Each rule has its fixtures, errors (`_E_`) beside successes:

| Fixtures | |
|---|---|
| [`functionApplication/generics/`](tests/definition/valueSpecification/functionExpression/functionApplication/generics/) `typeParameter_*`, `multiplicityParameter_*` | a parameter of the function |
| same folder, `functionTypeWithParameters_*`, `lambdaWithParameters_*` | a parameter of the function type |
| same folder, `invariant_*`, `contravariantMultiplicity_*`, `invariantMultiplicity_*`, `multiplicityArgument_*`, `columnMultiplicity_*` | which types fit for one another |
| [`class/typeAndMulParam/`](tests/definition/class/typeAndMulParam/) `variance*` | the marks of a class |
