/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.wicket.islands.serializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.JsonIdentityInfo;
import com.fasterxml.jackson.annotation.JsonIdentityReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonKey;
import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.ObjectIdGenerators;

import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tests for {@link JacksonIslandSerializer}.
 */
class JacksonIslandSerializerTest
{
	public record Point(int x, int y)
	{
	}

	public enum Color
	{
		RED
	}

	/**
	 * A class Jackson would write through its getters, like an entity.
	 */
	public static class Customer
	{
		public String getName()
		{
			return "Ann";
		}

		public String getPasswordHash()
		{
			return "secret";
		}
	}

	public record Order(Customer customer)
	{
	}

	public record Discounts(Map<Customer, Integer> percentages)
	{
	}

	public record Account(String name, @JsonIgnore String passwordHash)
	{
	}

	/**
	 * Has only its id in the JSON.
	 */
	@JsonIdentityInfo(generator = ObjectIdGenerators.PropertyGenerator.class, property = "id")
	@JsonIdentityReference(alwaysAsId = true)
	public record User(long id, String email)
	{
	}

	public record Cell(int x, int y)
	{
		@JsonKey
		public String key()
		{
			return x + "," + y;
		}
	}

	public interface Identifier
	{
	}

	public record CustomerId(@JsonValue long id) implements Identifier
	{
	}

	public record Totals(Map<Identifier, Integer> totals)
	{
	}

	public abstract static class Shape
	{
	}

	public static class Circle extends Shape
	{
		@JsonValue
		public String name()
		{
			return "circle";
		}
	}

	public record Areas(Map<Shape, Integer> areas)
	{
	}

	public record Everything(List<Point> points, Map<String, Integer> counts, Color color,
		LocalDate day, UUID id, Optional<String> none)
	{
	}

	private final JacksonIslandSerializer serializer = new JacksonIslandSerializer();

	@Test
	void roundTripsRecords()
	{
		assertEquals(new Point(1, 2), serializer.fromJson(serializer.toJson(new Point(1, 2)),
			Point.class));
	}

	@Test
	void writesRecordsCollectionsMapsEnumsAndSingleValues()
	{
		assertEquals("{\"points\":[{\"x\":1,\"y\":2}],\"counts\":{\"a\":1},\"color\":\"RED\"," +
			"\"day\":\"2026-11-10\",\"id\":\"00000000-0000-0001-0000-000000000002\",\"none\":null}",
			serializer.toJson(new Everything(List.of(new Point(1, 2)), Map.of("a", 1), Color.RED,
				LocalDate.of(2026, 11, 10), new UUID(1, 2), Optional.empty())));
	}

	@Test
	void refusesClassesWrittenThroughTheirGetters()
	{
		IslandSerializationException e = assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(new Customer()));
		assertTrue(e.getCause().getMessage().contains(Customer.class.getName()),
			e.getCause().getMessage());
		assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(new Order(new Customer())));
		assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(List.of(new Customer())));
	}

	@Test
	void refusesClassesAsMapKeys()
	{
		IslandSerializationException e = assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(Map.of(new Customer(), 1)));
		assertTrue(e.getCause().getMessage().contains("keys of a map, not a " +
			Customer.class.getName()), e.getCause().getMessage());
		assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(new Discounts(Map.of(new Customer(), 1))));
	}

	@Test
	void refusesRecordsAndCollectionsAsMapKeys()
	{
		assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(Map.of(new Account("Ann", "secret"), 1)));
		assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(Map.of(List.of("Ann"), 1)));
		assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(Map.of(Map.of("Ann", 1), 1)));
	}

	@Test
	void refusesCollectionsAsMapKeysWhenTheirJsonIsUnwrapped()
	{
		JacksonIslandSerializer unwrapping = new JacksonIslandSerializer(
			JacksonIslandSerializer.defaultMapperBuilder()
				.enable(SerializationFeature.WRITE_SINGLE_ELEM_ARRAYS_UNWRAPPED)
				.build());

		assertThrows(IslandSerializationException.class,
			() -> unwrapping.toJson(Map.of(List.of(new User(7, "ann@example.com")), 1)));
	}

	@Test
	void refusesMapKeysWhoseJsonIsShorterThanTheirToString()
	{
		User user = new User(7, "ann@example.com");
		assertEquals("[7]", serializer.toJson(List.of(user)));

		assertThrows(IslandSerializationException.class, () -> serializer.toJson(Map.of(user, 1)));
		assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(Map.of(Optional.of(user), 1)));
		assertThrows(IslandSerializationException.class,
			() -> serializer.toJson(Map.of(new AtomicReference<>(user), 1)));
	}

	@Test
	void writesMapKeysThatAreSingleValues()
	{
		Map<Object, Integer> counts = new LinkedHashMap<>();
		counts.put(7, 1);
		counts.put(Color.RED, 2);
		counts.put(LocalDateTime.of(2026, 11, 10, 9, 0), 3);
		counts.put(new UUID(1, 2), 4);
		counts.put(new Cell(1, 2), 5);
		counts.put(StandardCharsets.UTF_8, 6);
		counts.put(new Timestamp(0), 7);

		assertEquals("{\"7\":1,\"RED\":2,\"2026-11-10T09:00\":3," +
			"\"00000000-0000-0001-0000-000000000002\":4,\"1,2\":5,\"UTF-8\":6," +
			"\"1970-01-01T00:00:00.000Z\":7}",
			serializer.toJson(counts));
	}

	@Test
	void writesMapKeysByTheirOwnClass()
	{
		assertEquals("{\"totals\":{\"5\":1}}",
			serializer.toJson(new Totals(Map.of(new CustomerId(5), 1))));
		assertEquals("{\"areas\":{\"circle\":1}}",
			serializer.toJson(new Areas(Map.of(new Circle(), 1))));
	}

	@Test
	void customMapperDecidesForItself()
	{
		assertTrue(new JacksonIslandSerializer(JsonMapper.builder().build())
			.toJson(new Customer())
			.contains("secret"));
	}

	@Test
	void rejectsUnknownProperties()
	{
		assertThrows(IslandSerializationException.class,
			() -> serializer.fromJson("{\"x\":1,\"y\":2,\"z\":3}", Point.class));
	}

	@Test
	void rejectsMalformedJson()
	{
		assertThrows(IslandSerializationException.class,
			() -> serializer.fromJson("{\"x\":", Point.class));
	}

	public record Period(LocalDate from, LocalDateTime at)
	{
	}

	@Test
	void readsLocalDatesInTheirOwnShape()
	{
		assertEquals(new Period(LocalDate.of(2026, 12, 16), LocalDateTime.of(2026, 12, 16, 0, 30)),
			serializer.fromJson("{\"from\":\"2026-12-16\",\"at\":\"2026-12-16T00:30:00\"}",
				Period.class));
	}

	@Test
	void rejectsTheUtcStringOfAJavaScriptDateForALocalDate()
	{
		assertThrows(IslandSerializationException.class,
			() -> serializer.fromJson("\"2026-12-15T23:30:00.000Z\"", LocalDate.class));
	}

	@Test
	void rejectsAnOffsetForALocalDateTime()
	{
		assertThrows(IslandSerializationException.class,
			() -> serializer.fromJson("\"2026-12-15T23:30:00.000Z\"", LocalDateTime.class));
		assertThrows(IslandSerializationException.class,
			() -> serializer.fromJson("\"2026-12-16T00:30:00+01:00\"", LocalDateTime.class));
	}

	@Test
	void writesAndReadsAZonedDateTimeWithItsZone()
	{
		ZonedDateTime at = ZonedDateTime.of(2026, 12, 16, 0, 30, 0, 0,
			ZoneId.of("Europe/Amsterdam"));

		String json = serializer.toJson(at);

		assertEquals("\"2026-12-16T00:30:00+01:00[Europe/Amsterdam]\"", json);
		assertEquals(at, serializer.fromJson(json, ZonedDateTime.class));
	}

	@Test
	void keepsTheOffsetOfAnOffsetDateTime()
	{
		OffsetDateTime at = serializer.fromJson("\"2026-12-16T00:30:00+01:00\"",
			OffsetDateTime.class);

		assertEquals(ZoneOffset.ofHours(1), at.getOffset());
		assertEquals(0, at.getHour());
	}

	@Test
	void doesNotHonourTypeInformationInTheInput()
	{
		assertThrows(IslandSerializationException.class, () -> serializer
			.fromJson("{\"@class\":\"java.util.ArrayList\",\"x\":1,\"y\":2}", Point.class));
	}
}
