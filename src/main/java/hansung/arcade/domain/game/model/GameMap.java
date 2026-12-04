package hansung.arcade.domain.game.model;

import java.util.List;
import java.util.Optional;

/**
 * 경기 한 판의 맵 사본. 경기마다 새로 읽으므로 블럭이 부서져도 다른 경기에는 영향이 없다.
 * 칸마다 바닥 층(바뀌지 않음)과 블럭 층(비면 null)이 있다. 맵 바깥은 막힌 칸이다.
 * 블럭이 부서지거나({@link #hitBlock}) 밀려 나가면({@link #moveBlock}) 그 칸의 바닥이 다시 드러난다.
 * 일부 블럭은 다 부서질 때 늘 같은 아이템을 떨어뜨린다(고정 드롭).
 *
 * <p>밀리는 상자는 덤불 칸으로도 밀려 들어간다({@link #canTakeBlock}). 그러면 블럭 층은 상자가 되고 덤불은 상자 위를 덮은 채
 * 남는다({@link #hasBush}). 상자가 다 부서지거나 다시 밀려 나가면 덤불이 다시 드러난다 (클라이언트 TileMap과 같다).</p>
 */
public final class GameMap {

    public static final int TILE_SIZE = 40;

    private final String id;
    private final Tile[][] ground;
    private final Tile[][] blocks;
    private final ItemType[][] fixedDrops;
    /** 덤불 속으로 밀려 들어간 상자가 있어 상자 위를 덤불이 덮고 있는 칸 */
    private final boolean[][] bushOverBlock;
    private final List<Cell> spawns;

    GameMap(String id, Tile[][] ground, Tile[][] blocks, ItemType[][] fixedDrops, List<Cell> spawns) {
        this.id = id;
        this.ground = ground;
        this.blocks = blocks;
        this.fixedDrops = fixedDrops;
        this.bushOverBlock = new boolean[ground.length][ground.length == 0 ? 0 : ground[0].length];
        this.spawns = List.copyOf(spawns);
    }

    public String id() {
        return id;
    }

    public int columns() {
        return ground[0].length;
    }

    public int rows() {
        return ground.length;
    }

    public double pixelWidth() {
        return columns() * (double) TILE_SIZE;
    }

    public double pixelHeight() {
        return rows() * (double) TILE_SIZE;
    }

    public boolean isInside(int col, int row) {
        return col >= 0 && col < columns() && row >= 0 && row < rows();
    }

    /** 위에 보이는 타일: 블럭이 있으면 블럭, 없으면 바닥 */
    public Tile tileAt(int col, int row) {
        Tile block = blocks[row][col];
        return block != null ? block : ground[row][col];
    }

    /** 바닥 층 타일. 위에 블럭·덤불이 있어도 그 아래 바닥이다 (클라이언트 TileMap.groundAt). 맵 안에서만 부른다 */
    Tile groundAt(int col, int row) {
        return ground[row][col];
    }

    public boolean isSolid(int col, int row) {
        return !isInside(col, row) || tileAt(col, row).isSolid();
    }

    /** 덤불이 덮고 있는 칸인지. 덤불 칸이거나, 덤불 속으로 밀려 들어간 상자가 있는 칸이다 (클라이언트 TileMap.hasBush) */
    public boolean hasBush(int col, int row) {
        return isInside(col, row) && (blocks[row][col] == Tile.BUSH || bushOverBlock[row][col]);
    }

    /**
     * 밀리는 블럭을 옮겨 놓을 수 있는 맵 칸인지. 아무것도 놓이지 않은 바닥이거나 덤불이다 (클라이언트 TileMap.canTakeBlock).
     * 물풍선·아이템·사람·물줄기는 부르는 쪽이 따로 본다.
     */
    public boolean canTakeBlock(int col, int row) {
        return isInside(col, row) && (blocks[row][col] == null || blocks[row][col] == Tile.BUSH);
    }

    /**
     * 물줄기로 한 번 맞힌다. 부서지는 블럭만 약해지거나 부서진다. 덤불 속 상자가 다 부서지면 덤불이 드러난다.
     *
     * @return 칸이 바뀌었는지
     */
    public boolean hitBlock(int col, int row) {
        if (!isInside(col, row) || blocks[row][col] == null || !blocks[row][col].isDestructible()) {
            return false;
        }
        Tile left = blocks[row][col].afterHit();
        if (left == null) {
            clearBlock(col, row);
        } else {
            blocks[row][col] = left;
        }
        return true;
    }

    /** 블럭을 치운다. 덤불 속 상자였으면 덤불이 남는다 */
    private void clearBlock(int col, int row) {
        blocks[row][col] = bushOverBlock[row][col] ? Tile.BUSH : null;
        bushOverBlock[row][col] = false;
    }

    /**
     * 밀리는 블럭을 (col, row)에서 (toCol, toRow)로 옮긴다 (클라이언트 TileMap.moveBlock). 원래 칸은 바닥이 드러난다.
     * 도착 칸이 덤불이면 상자가 덤불 속으로 들어가고, 덤불 속에서 밀려 나가면 원래 칸에 덤불이 남는다.
     * 고정 드롭도 블럭을 따라 옮긴다. 그래서 블럭이 새 칸에서 다 부서지면 그 칸에서 나오고, 원래 칸에서는 다시 나오지 않는다.
     *
     * @throws IllegalArgumentException 옮길 칸에 밀리는 블럭이 없거나, 도착할 칸이 맵 밖이거나 바닥·덤불이 아닌 경우
     */
    void moveBlock(int col, int row, int toCol, int toRow) {
        if (!isInside(col, row) || blocks[row][col] == null || !blocks[row][col].isPushable()) {
            throw new IllegalArgumentException("(%d, %d) 칸에 밀리는 블럭이 없습니다.".formatted(col, row));
        }
        if (!canTakeBlock(toCol, toRow)) {
            throw new IllegalArgumentException("(%d, %d) 칸은 블럭을 옮겨 놓을 빈 바닥이나 덤불이 아닙니다.".formatted(toCol, toRow));
        }
        Tile block = blocks[row][col];
        clearBlock(col, row);
        bushOverBlock[toRow][toCol] = blocks[toRow][toCol] == Tile.BUSH;
        blocks[toRow][toCol] = block;
        // 도착 칸은 블럭이 없는 칸이나 덤불이라 고정 드롭이 남아 있을 수 없다(MapLoader가 덤불 칸의 고정 드롭을 막는다).
        // 남아 있더라도 나올 블럭이 없으므로 상자 것으로 덮어쓴다
        fixedDrops[toRow][toCol] = fixedDrops[row][col];
        fixedDrops[row][col] = null;
    }

    /**
     * 이 칸의 블럭이 다 부서질 때 늘 나오는 아이템. 맵 파일 [item] 층에 적은 값이다.
     * 고정 드롭이 아닌 칸에서 아이템이 나올지는 확률로 정한다.
     *
     * <p>블럭이 다 부서져 떨어뜨리면 {@link #takeFixedDrop}이 그 칸을 비운다. 밀리는 상자(캠프 울트라 칸은 모두 상자다)가
     * 옮겨 가면 {@link #moveBlock}이 고정 드롭도 함께 옮긴다.</p>
     *
     * @return 고정 드롭이 없거나 맵 바깥이면 비어 있다
     */
    public Optional<ItemType> fixedDrop(int col, int row) {
        if (!isInside(col, row)) {
            return Optional.empty();
        }
        return Optional.ofNullable(fixedDrops[row][col]);
    }

    /** 고정 드롭을 꺼내고 그 칸을 비운다. 같은 칸에서 두 번 떨어지지 않게 한다 */
    Optional<ItemType> takeFixedDrop(int col, int row) {
        Optional<ItemType> drop = fixedDrop(col, row);
        if (drop.isPresent()) {
            fixedDrops[row][col] = null;
        }
        return drop;
    }

    /** 스폰 칸. 맵 파일의 1, 2, 3 … 순서 */
    public List<Cell> spawns() {
        return spawns;
    }

    public static int colAt(double pixelX) {
        return (int) Math.floor(pixelX / TILE_SIZE);
    }

    public static int rowAt(double pixelY) {
        return (int) Math.floor(pixelY / TILE_SIZE);
    }

    public static double centerX(int col) {
        return col * TILE_SIZE + TILE_SIZE / 2.0;
    }

    public static double centerY(int row) {
        return row * TILE_SIZE + TILE_SIZE / 2.0;
    }
}
